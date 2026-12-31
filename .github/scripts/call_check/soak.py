"""긴 통화를 되풀이해 저절로 끊기는지 본다. 사용법: soak.py <debug APK> <결과 폴더> <aiortc|chrome> <횟수> <분>

끊기면 원인을 가를 수 있게 기기와 러너 양쪽에서 UDP 헤더를 남기고, 1초마다 상태를 기록한다.
"""
import asyncio
import json
import os
import subprocess
import sys
import time

import run as check
from run import PKG, adb, expect, failures, out, recordings, results, run, sh, tap

kind, repeats, minutes = sys.argv[3], int(sys.argv[4]), float(sys.argv[5])


async def call(peer, number):
    await run(sh, "input keyevent KEYCODE_WAKEUP")
    await run(sh, f"am start -W -n {PKG}/.MainActivity")
    await asyncio.sleep(4)
    adb("shell", "rm -f /data/local/tmp/guest.pcap")
    guest = subprocess.Popen(["adb", "shell", "tcpdump -i any -s 60 -w /data/local/tmp/guest.pcap udp and not port 53"],
                             stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    host_file = out / f"{number}-host.pcap"
    host = subprocess.Popen(["sudo", "tcpdump", "-i", "lo", "-s", "60", "-U", "-w", str(host_file), "udp and not port 53"],
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    await peer.ring()
    rows, start = [], time.time()
    ok = await tap("응답")
    if ok:
        try:
            await asyncio.wait_for(peer.connected.wait(), 60)
        except asyncio.TimeoutError:
            ok = False
    await asyncio.sleep(3)
    await run(sh, "input keyevent KEYCODE_HOME")
    start, last, dropped = time.time(), await peer.packets(), None
    while ok and time.time() - start < minutes * 60:
        before = time.time()
        await asyncio.sleep(1)
        lag = time.time() - before - 1
        now = await peer.packets()
        rows.append((round(time.time(), 2), now - last, round(lag, 3), round(os.getloadavg()[0], 1), peer_state(peer)))
        last = now
        if len(rows) % 5 == 0 and not await run(recordings):
            dropped = round(time.time() - start)
            break
    subprocess.run(["sudo", "pkill", "-INT", "tcpdump"])
    adb("shell", "pkill -INT tcpdump")
    guest.wait(10), host.wait(10)
    slow = [row for row in rows if row[1] < 40 or row[2] > 0.3]
    detail = {"seconds": round(time.time() - start), "dropped_at": dropped, "slow_seconds": len(slow), "slow": slow[:20],
              "max_lag": max((row[2] for row in rows), default=0), "max_load": max((row[3] for row in rows), default=0)}
    expect(f"{number}번째 {minutes:g}분 통화 유지", ok and dropped is None, detail)
    (out / f"{number}-timeline.json").write_text(json.dumps(rows))
    if dropped or slow:
        adb("pull", "/data/local/tmp/guest.pcap", str(out / f"{number}-guest.pcap"))
        (out / f"{number}-logcat.txt").write_text(adb("logcat", "-d"))
    else:
        subprocess.run(["sudo", "rm", "-f", str(host_file)])
    adb("logcat", "-c")
    await peer.hangup()
    await asyncio.sleep(8)


def peer_state(peer):
    return peer.ice if kind == "chrome" else (peer.pc.iceConnectionState if peer.pc else "none")


async def calls(peer):
    await run(check.set_up)
    adb("logcat", "-G", "16M")
    await run(sh, "settings put system screen_off_timeout 1800000")
    await check.unlock()
    await check.register()
    for number in range(1, repeats + 1):
        await call(peer, number)


async def main():
    out.mkdir(parents=True, exist_ok=True)
    try:
        if kind == "aiortc":
            from server import Peer
            peer = Peer()
            await peer.app()
            await calls(peer)
        else:
            from playwright.async_api import async_playwright
            from chrome_peer import ChromePeer, Relay
            await Relay().start()
            async with async_playwright() as playwright:
                browser = await playwright.chromium.launch(channel="chrome", args=[
                    "--disable-features=WebRtcHideLocalIpsWithMdns", "--autoplay-policy=no-user-gesture-required"])
                peer = ChromePeer(await browser.new_page())
                peer.accept_calls = peer.recover = False
                await peer.start()
                await calls(peer)
    finally:
        (out / "results.json").write_text(json.dumps(results, ensure_ascii=False, indent=2))
    print(f"실패 {len(failures)}건", *failures, sep="\n  ")
    sys.exit(bool(failures))


asyncio.run(main())
