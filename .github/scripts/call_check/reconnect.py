"""통화 중 네트워크를 끊어 다시 이어지는지 본다. 사용법: reconnect.py <debug APK> <결과 폴더>

시그널링 서버(backend 저장소의 signaling)가 SERVER_PORT에서 실행 중이어야 한다.
"""
import asyncio
import json
import subprocess
import sys
import time

from playwright.async_api import async_playwright

import run as check
from chrome_peer import ChromePeer, Relay
from run import PKG, adb, expect, failures, find, out, record, recordings, results, run, screenshot, sh, tap



# UDP를 막은 동안 sudo를 새로 부르면 호스트 이름을 찾느라 40초쯤 멈출 수 있어, 관리자 셸을 미리 열어 둔다.
root = subprocess.Popen(["sudo", "sh"], stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True)


def as_root(command):
    root.stdin.write(f"{command}; echo $?\n")
    root.stdin.flush()
    if (code := root.stdout.readline().strip()) != "0":
        raise RuntimeError(f"{command}: {code}")


def media(cut):
    """에뮬레이터와 Chrome은 같은 러너에 있어 UDP가 모두 lo로 지나간다. DNS 응답(출발 포트 53)은 남긴다."""
    if cut:
        as_root("iptables -I INPUT -i lo -p udp -j DROP && "
                "iptables -I INPUT -i lo -p udp -m multiport --ports 53 -j ACCEPT")
    else:
        as_root("iptables -F INPUT")


def ended_log(since):
    lines = adb("logcat", "-d", "-v", "epoch", "WebRtcManager:*", "*:S").splitlines()
    return [line.split("WebRtcManager:", 1)[-1].strip() for line in lines
            if "Call ended" in line and float(line.split()[0]) >= since]


class Timeline:
    """1초마다 상대가 받은 패킷 수를 남긴다."""

    def __init__(self, peer):
        self.peer, self.rows, self.task = peer, [], None

    def __enter__(self):
        self.task = asyncio.create_task(self.loop())
        return self

    def __exit__(self, *_):
        self.task.cancel()

    async def loop(self):
        last = await self.peer.packets()
        while True:
            await asyncio.sleep(1)
            now = await self.peer.packets()
            self.rows.append((round(time.time(), 1), now - last))
            last = now

    def longest_gap(self):
        """소리가 끊긴 가장 긴 시간(초). 1초에 10개보다 적게 온 구간."""
        best = current = 0
        for _, count in self.rows:
            current = current + 1 if count < 10 else 0
            best = max(best, current)
        return best

    def flowing(self, seconds=5):
        """최근 몇 초 동안 1초에 평균 40개, 가장 적은 초도 30개 넘게 왔는지 본다. 세는 시점에 따라 1초의 개수는 조금씩 다르다."""
        counts = [count for _, count in self.rows[-seconds:]]
        return len(counts) == seconds and min(counts) >= 30 and sum(counts) >= 40 * seconds


async def connect(peer, app_role):
    await run(sh, "input keyevent KEYCODE_WAKEUP")
    await run(sh, "wm dismiss-keyguard")
    if app_role == "callee":
        peer.accept_calls = False
        await run(sh, f"am start -W -n {PKG}/.MainActivity")
        await asyncio.sleep(4)
        await peer.ring()
        if not await tap("응답"):
            return False
    else:
        peer.accept_calls = True
        await run(sh, f"am start -W -n {PKG}/.MainActivity -a android.intent.action.VIEW -d tel:01000000000")
        await asyncio.sleep(3)
        peer.connected.clear()
        # 번호가 비어 있으면 첫 번째 누름은 마지막에 건 번호를 채우기만 한다.
        for _ in range(2):
            before = peer.call_id
            if not await tap("통화"):
                return False
            for _ in range(10):
                if peer.call_id != before:
                    break
                await asyncio.sleep(0.5)
            else:
                continue
            break
    try:
        await asyncio.wait_for(peer.connected.wait(), 60)
    except asyncio.TimeoutError:
        await run(screenshot, f"{app_role}-not-connected")
        return False
    await asyncio.sleep(8)
    return True


async def scenario(peer, relay, app_role, name, seconds, cut, restore, recovers=True, check_gap=None):
    title = f"{'받은' if app_role == 'callee' else '건'} 통화, {name}"
    if not await connect(peer, app_role):
        expect(title, False, "통화가 연결되지 않음")
        return await finish(peer)
    start = time.time()
    with Timeline(peer) as line:
        await asyncio.sleep(3)
        await cut()
        await asyncio.sleep(min(seconds, 9))
        await run(screenshot, f"{app_role}-{name}")
        await asyncio.sleep(max(seconds - (time.time() - start - 3), 0))
        await restore()
        restored = time.time()
        cut_seconds = round(restored - start - 3)
        while time.time() - restored < 25 and not line.flowing():
            await asyncio.sleep(1)
        await asyncio.sleep(3)
        alive = line.flowing() and bool(await run(recordings)) and not peer.ended.is_set()
        state = {"alive": alive, "cut": cut_seconds, "gap": line.longest_gap(), "ended": await run(ended_log, start),
                 "events": [(round(t - start, 1), text) for t, text in peer.events if t >= start],
                 "packets": [count for _, count in line.rows]}
    expect(title, alive and (check_gap is None or state["gap"] <= check_gap), state)
    await finish(peer)


async def lasting_cut(peer, app_role):
    """끝까지 이어지지 않으면 앱이 스스로 통화를 끝내는지 본다."""
    title = f"{'받은' if app_role == 'callee' else '건'} 통화, 계속 끊김"
    if not await connect(peer, app_role):
        expect(title, False, "통화가 연결되지 않음")
        return await finish(peer)
    start = time.time()
    await run(media, True)
    seconds = None
    while time.time() - start < 90:
        if not await run(recordings):
            seconds = round(time.time() - start)
            break
        await asyncio.sleep(1)
    await run(media, False)
    expect(title, seconds is not None, {"seconds": seconds, "ended": await run(ended_log, start)})
    await finish(peer)


NOTICE = "전화를 연결하지 못했어요"


async def dial(peer):
    """앱에서 전화를 걸고 상대에게 벨이 울릴 때까지 기다린다."""
    await run(sh, "input keyevent KEYCODE_WAKEUP")
    await run(sh, "wm dismiss-keyguard")
    await run(sh, f"am start -W -n {PKG}/.MainActivity -a android.intent.action.VIEW -d tel:01000000000")
    await asyncio.sleep(3)
    for _ in range(2):
        before = peer.ringing
        if not await tap("통화"):
            return False
        for _ in range(10):
            if peer.ringing != before:
                return True
            await asyncio.sleep(0.5)
    return False


async def connected(peer, seconds):
    """통화가 연결되고 소리가 오갈 때까지 걸린 시간. 연결되지 않으면 None."""
    start = time.time()
    try:
        await asyncio.wait_for(peer.connected.wait(), seconds)
    except asyncio.TimeoutError:
        return None
    took = round(time.time() - start, 1)
    await asyncio.sleep(3)
    with Timeline(peer) as line:
        await asyncio.sleep(7)
        return took if line.flowing() and await run(recordings) else None


async def lost_accept(peer, relay):
    """받기를 누른 순간 대기 연결이 죽어 있어 수락이 사라져도 연결되는지 본다."""
    title = "받은 통화, 수락이 사라짐"
    start = time.time()
    peer.accept_calls = False
    await run(sh, f"am start -W -n {PKG}/.MainActivity")
    await asyncio.sleep(4)
    await peer.ring()
    await asyncio.sleep(3)
    relay.freeze()
    if not await tap("응답"):
        expect(title, False, "전화를 받지 못함")
        return await finish(peer)
    seconds = await connected(peer, 25)
    await run(screenshot, "lost-accept")
    expect(title, seconds is not None, {"seconds": seconds, "events": peer.events, "ended": await run(ended_log, start)})
    await finish(peer)


async def callee_offline(peer, relay):
    """받은 뒤 앱이 계속 연결되지 않으면 스스로 끝내고, 다시 연결됐을 때 건 쪽의 벨도 멈추는지 본다."""
    title = "받은 통화, 받은 뒤 계속 끊김"
    start = time.time()
    peer.accept_calls = False
    await run(sh, f"am start -W -n {PKG}/.MainActivity")
    await asyncio.sleep(4)
    await peer.ring()
    await asyncio.sleep(3)
    relay.freeze()
    relay.mode = "refuse"
    ended = []
    if await tap("응답"):
        answered = time.time()
        while time.time() - answered < 45 and not ended:
            await asyncio.sleep(0.5)
            ended = await run(ended_log, start)
    still_ringing = not peer.ended.is_set()
    relay.mode = "pass"
    try:
        await asyncio.wait_for(peer.ended.wait(), 40)
    except asyncio.TimeoutError:
        pass
    expect(title, ended and "connect_timeout" in ended[0] and still_ringing and peer.ended.is_set(),
           {"ended": ended, "events": peer.events})
    await finish(peer)


async def long_ring(peer):
    """받지 않는 전화를 앱이 먼저 끊지 않고, 늦게 받아도 연결되는지 본다."""
    title = "건 통화, 75초 동안 울린 뒤 받음"
    start = time.time()
    peer.accept_calls = False
    if not await dial(peer):
        expect(title, False, "전화를 걸지 못함")
        return await finish(peer)
    await asyncio.sleep(75)
    ended = await run(ended_log, start)
    await peer.answer()
    seconds = await connected(peer, 20)
    expect(title, not ended and seconds is not None, {"seconds": seconds, "ended_while_ringing": ended})
    await finish(peer)


async def never_connects(peer, app_role):
    """전화를 받은 뒤 상대의 신호가 오지 않으면 20초쯤 뒤에 스스로 끝내고 화면으로 알리는지 본다."""
    title = f"{'받은' if app_role == 'callee' else '건'} 통화, 받은 뒤 연결되지 않음"
    start = time.time()
    peer.negotiate = False
    peer.accept_calls = app_role == "caller"
    if app_role == "callee":
        await run(sh, f"am start -W -n {PKG}/.MainActivity")
        await asyncio.sleep(4)
        await peer.ring()
        ready = await tap("응답")
    else:
        ready = await dial(peer)
    answered = time.time()
    ended, shown = [], False
    while ready and time.time() - answered < 45 and not ended:
        await asyncio.sleep(0.5)
        ended = await run(ended_log, start)
    seconds = round(time.time() - answered, 1)
    await asyncio.sleep(0.5)
    await run(screenshot, f"{app_role}-never-connects")
    if ended and app_role == "caller":  # 수신 화면은 토스트로 알려 화면 정보에 나오지 않으므로 캡처로 본다.
        shown = await run(find, NOTICE) is not None
    peer.negotiate = True
    expect(title, ended and "connect_timeout" in ended[0] and 15 <= seconds <= 30 and (shown or app_role == "callee"),
           {"seconds": seconds, "ended": ended, "shown": shown, "events": peer.events})
    await finish(peer)


async def finish(peer):
    await peer.hangup()
    await asyncio.sleep(6)
    if await run(recordings):  # 다음 시험에 영향이 없도록 남은 통화를 끝낸다.
        await tap("통화 종료", 10)
        await asyncio.sleep(3)
    await run(sh, "input keyevent KEYCODE_HOME")
    await asyncio.sleep(2)


async def main():
    out.mkdir(parents=True, exist_ok=True)
    record("기기", {"sdk": sh("getprop ro.build.version.sdk"), "release": sh("getprop ro.build.version.release_or_codename")})
    relay = Relay()
    await relay.start()
    async with async_playwright() as playwright:
        browser = await playwright.chromium.launch(channel="chrome", args=[
            "--disable-features=WebRtcHideLocalIpsWithMdns", "--autoplay-policy=no-user-gesture-required"])
        peer = ChromePeer(await browser.new_page())
        await peer.start()
        await run(check.set_up)
        await run(sh, "settings put system screen_off_timeout 1800000")

        async def set_media(cut):
            await run(media, cut)

        async def set_all(cut):
            await run(media, cut)
            relay.set("hold" if cut else "pass")

        async def set_airplane(cut):
            await run(sh, f"cmd connectivity airplane-mode {'enable' if cut else 'disable'}")

        async def set_signaling(cut):
            relay.set("refuse" if cut else "pass")

        try:
            await check.unlock()
            await check.register()
            await lost_accept(peer, relay)
            await callee_offline(peer, relay)
            await long_ring(peer)
            for role in ("callee", "caller"):
                await never_connects(peer, role)
            for role in ("callee", "caller"):
                for name, seconds, change, gap in (
                    ("음성 6초 끊김", 6, set_media, None),
                    ("음성 15초 끊김", 15, set_media, None),
                    ("시그널링 5초 끊김", 5, set_signaling, 1),
                    ("모두 12초 끊김", 12, set_all, None),
                    ("비행기 모드 10초", 10, set_airplane, None),
                ):
                    await scenario(peer, relay, role, name, seconds, lambda: change(True), lambda: change(False),
                                   check_gap=gap)
                await lasting_cut(peer, role)
            crashes = await run(check.crashes)
            expect("시험 중 앱 종료 없음", not crashes, crashes[:5])
        finally:
            media(False)
            (out / "logcat.txt").write_text(adb("logcat", "-d"))
            (out / "results.json").write_text(json.dumps(results, ensure_ascii=False, indent=2))
        await browser.close()
    print(f"실패 {len(failures)}건", *failures, sep="\n  ")
    sys.exit(bool(failures))


asyncio.run(main())
