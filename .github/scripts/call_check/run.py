"""에뮬레이터에서 실제 앱으로 전화를 받아 본다. 사용법: run.py <debug APK> <결과 폴더>

계측 테스트는 앱에 백그라운드 실행 권한을 더 주므로 쓰지 않고 adb로만 조작한다.
에뮬레이터는 adb root가 되는 google_apis 이미지여야 한다.
"""
import asyncio
import json
import pathlib
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from server import PORT, Peer

PKG = "org.duckdns.dorandoran.callaiassistant"
PIN = "1234"
BACKGROUND_SECONDS = 60
WAKE_REPEATS = 10
PERMISSIONS = ["CALL_PHONE", "READ_CALL_LOG", "READ_CONTACTS", "READ_PHONE_STATE", "READ_PHONE_NUMBERS",
               "RECORD_AUDIO", "POST_NOTIFICATIONS"]
SCREENS = ["CallIntroPromptActivity", "MyPhoneNumberActivity", "OneClickReplyActivity",
           "ServiceTermsActivity", "SettingsActivity", "VoiceCloneSettingsActivity", "VoiceTrainingActivity"]
apk, out = sys.argv[1], pathlib.Path(sys.argv[2])
results, failures = {}, []


def adb(*args, check=False):
    r = subprocess.run(["adb", *args], capture_output=True, text=True, errors="replace", timeout=180)
    if check and r.returncode:
        raise RuntimeError(f"adb {' '.join(args)}: {r.stdout}{r.stderr}")
    return r.stdout.strip()


def sh(command):
    return adb("shell", command)


async def run(function, *args):
    return await asyncio.to_thread(function, *args)


def expect(name, ok, detail):
    results[name] = {"ok": bool(ok), "detail": detail}
    print(("PASS " if ok else "FAIL ") + name, json.dumps(detail, ensure_ascii=False), flush=True)
    if not ok:
        failures.append(name)


def record(name, detail):
    results[name] = {"detail": detail}
    print("INFO " + name, json.dumps(detail, ensure_ascii=False), flush=True)


def screenshot(name):
    data = subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout
    (out / f"{name}.png").write_bytes(data)


def find(label):
    sh("uiautomator dump /sdcard/ui.xml")
    try:
        root = ET.fromstring(sh("cat /sdcard/ui.xml"))
    except ET.ParseError:
        return None
    for node in root.iter("node"):
        if label in (node.get("content-desc"), node.get("text")):
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.get("bounds")))
            return (x1 + x2) // 2, (y1 + y2) // 2
    return None


async def tap(label, timeout=30):
    end = time.time() + timeout
    while time.time() < end:
        point = await run(find, label)
        if point:
            await run(sh, f"input tap {point[0]} {point[1]}")
            return True
        await asyncio.sleep(1)
    await run(screenshot, "missing-" + label)
    return False


def awake():
    return "mWakefulness=Awake" in sh("dumpsys power | grep mWakefulness=")


def service_types():
    """포그라운드 서비스 종류. 전화 0x4, 마이크 0x80. API 33은 종류를 보여 주지 않아 unknown이다."""
    text = sh(f"dumpsys activity services {PKG}")
    if "isForeground=true" not in text:
        return "none"
    m = re.search(r"isForeground=true.*?types=(?:0x)?([0-9a-f]+)", text, re.S)
    return hex(int(m[1], 16)) if m else "unknown"


def recordings():
    uid = sh(f"pm list packages -U {PKG}").rsplit("uid:", 1)[-1].split(",")[0]
    text = sh("dumpsys audio")
    return [line.strip() for line in text.splitlines() if f"uid:{uid} " in line and "source client=" in line]


def voice_route():
    """통화 소리가 나가는 장치. 예: earpiece, speaker"""
    m = re.search(r"- STREAM_VOICE_CALL:.*?Devices: (\S+)", sh("dumpsys audio"), re.S)
    return m[1].split("(")[0] if m else "unknown"


def pid():
    return sh(f"pidof {PKG}")


def crashes():
    return [line for line in adb("logcat", "-d", "-b", "crash").splitlines() if PKG in line]


async def lock():
    await run(sh, "input keyevent KEYCODE_HOME")
    await run(sh, "input keyevent KEYCODE_SLEEP")
    end = time.time() + 20
    while await run(awake) and time.time() < end:
        await asyncio.sleep(0.5)
    if await run(awake):
        raise RuntimeError("화면을 끄지 못함")
    await asyncio.sleep(6)  # 자동 잠금 시간이 지나 실제로 잠기게 한다.


async def unlock():
    await run(sh, "input keyevent KEYCODE_WAKEUP")
    await run(sh, "wm dismiss-keyguard")
    await asyncio.sleep(1)
    if "mDreamingLockscreen=true" in await run(sh, "dumpsys window | grep mDreamingLockscreen"):
        await run(sh, f"input text {PIN}")
        await run(sh, "input keyevent KEYCODE_ENTER")
    await asyncio.sleep(2)


def set_up():
    adb("root")
    adb("wait-for-device")
    # 부팅 직후 저장 공간이 아직 잠겨 있으면 앱 화면을 열 수 없다.
    end = time.time() + 120
    while sh("getprop sys.user.0.ce_available") != "true" and time.time() < end:
        time.sleep(1)
    adb("uninstall", PKG)
    adb("install", apk, check=True)
    for name in PERMISSIONS:
        sh(f"pm grant {PKG} android.permission.{name}")
    sh(f"dumpsys deviceidle whitelist +{PKG}")
    sh("settings put system screen_off_timeout 600000")
    sh("settings put global stay_on_while_plugged_in 0")  # 에뮬레이터는 늘 충전 중이라 화면이 꺼지지 않는다.
    sh("settings put secure immersive_mode_confirmations confirmed")  # 시스템의 전체 화면 안내가 버튼을 가리지 않게 한다.
    for scale in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        sh(f"settings put global {scale} 0")
    prefs = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="has_requested_permissions" value="true" />
    <boolean name="onboarding_completed" value="true" />
</map>
"""
    local = out / "app_prefs.xml"
    local.write_text(prefs)
    adb("push", str(local), "/data/local/tmp/app_prefs.xml")
    local.unlink()
    sh("chmod 644 /data/local/tmp/app_prefs.xml")
    sh(f"run-as {PKG} sh -c 'mkdir -p shared_prefs no_backup && cp /data/local/tmp/app_prefs.xml shared_prefs/app_prefs.xml"
       " && echo 1 > no_backup/onboarding_initialized_v1'")


async def check_registration(peer):
    """앱을 처음 켜면 묻지 않고 한 번만 등록하고, 앱을 다시 켜도 받은 토큰을 그대로 쓴다."""
    start = time.time()
    await open_app(peer)
    record("첫 실행부터 수신 대기까지(초)", round(time.time() - start, 1))
    await run(sh, f"am force-stop {PKG}")
    await open_app(peer)
    expect("자동 등록 한 번, 재실행 뒤 토큰 유지", peer.registrations == ["{}"], len(peer.registrations))


async def open_app(peer):
    await run(sh, f"am start -W -n {PKG}/.MainActivity")
    end = time.time() + 60
    while not peer.listeners and time.time() < end:
        await asyncio.sleep(1)
    if not peer.listeners:
        await run(screenshot, "not-listening")
        raise RuntimeError("앱이 시그널링에 연결되지 않음")
    await asyncio.sleep(2)


async def answer(peer, name):
    if not await tap("응답"):
        return False
    try:
        await asyncio.wait_for(peer.connected.wait(), 60)
    except asyncio.TimeoutError:
        await run(screenshot, name + "-not-connected")
        return False
    await asyncio.sleep(5)
    return True


async def sample(peer, seconds):
    """2초마다 녹음이 막혔는지 확인하고 상대가 받은 패킷 수를 센다."""
    before, start, silenced, missing, lines = await peer.packets(), time.time(), 0, 0, []
    count = 0
    while time.time() - start < seconds:
        lines = await run(recordings)
        count += 1
        missing += not lines
        silenced += any(re.search(r"silenced:true|(?<!not )silenced$", line) for line in lines)
        await asyncio.sleep(2)
    elapsed = time.time() - start
    return {"samples": count, "silenced": silenced, "no_recording": missing,
            "packets_per_second": round((await peer.packets() - before) / elapsed, 1),
            "service_types": await run(service_types), "last": lines[:2]}


def carried(s):
    return s["samples"] > 0 and not s["silenced"] and not s["no_recording"] and s["packets_per_second"] > 10


async def end_call(peer):
    await peer.hangup()
    await asyncio.sleep(5)


async def check_background_mic(peer):
    await open_app(peer)
    record("대기 중 서비스 종류", await run(service_types))
    await peer.ring()
    if not await answer(peer, "background"):
        expect("앱을 내려도 마이크 유지", False, "통화가 연결되지 않음")
        return await end_call(peer)
    record("앱이 보일 때", await sample(peer, 10))
    await run(sh, "input keyevent KEYCODE_HOME")
    await asyncio.sleep(8)  # 앱을 내린 뒤 마이크를 막기까지의 유예 시간을 넘긴다.
    state = await sample(peer, BACKGROUND_SECONDS)
    expect("앱을 내려도 마이크 유지", carried(state), state)
    await end_call(peer)
    types = await run(service_types)
    expect("통화가 끝나면 전화 종류만 남음", types in ("0x4", "unknown"), types)


async def wake_rounds(peer, repeats):
    seconds = []
    for _ in range(repeats):
        await lock()
        start = time.time()
        await peer.ring()
        elapsed = None
        while time.time() - start < 10:
            if await run(awake):
                elapsed = round(time.time() - start, 2)
                break
            await asyncio.sleep(0.2)
        seconds.append(elapsed)
        await end_call(peer)
    return seconds


async def awake_while_ringing(peer):
    """화면 자동 꺼짐이 15초일 때 전화가 울리는 동안 2초마다 화면이 켜져 있는지 본다. 켜져 있던 표본 수를 돌려준다."""
    await run(sh, "settings put system screen_off_timeout 15000")
    await lock()
    await peer.ring()
    await asyncio.sleep(2)
    states = []
    for _ in range(20):
        states.append(await run(awake))
        await asyncio.sleep(2)
    await run(screenshot, "ringing")
    await run(sh, "settings put system screen_off_timeout 600000")
    await end_call(peer)
    return {"samples": len(states), "awake": sum(states)}


async def check_wake(peer, sdk):
    seconds = await wake_rounds(peer, WAKE_REPEATS)
    expect("잠금 상태 수신 때 화면 켜짐", all(s is not None for s in seconds), {"seconds": seconds})
    if sdk < 34:
        return
    await run(sh, f"appops set {PKG} USE_FULL_SCREEN_INTENT deny")
    seconds = await wake_rounds(peer, WAKE_REPEATS)
    expect("전체 화면 알림이 꺼졌을 때 화면 켜짐", all(s is not None for s in seconds), {"seconds": seconds})
    state = await awake_while_ringing(peer)
    expect("전체 화면 알림이 꺼졌을 때 울리는 동안 화면 켜짐", state["awake"] == state["samples"], state)
    await run(sh, f"appops set {PKG} USE_FULL_SCREEN_INTENT allow")


async def check_locked_answer(peer):
    await lock()
    await peer.ring()
    if not await answer(peer, "locked"):
        expect("잠금 화면에서 받아도 마이크 동작", False, "통화가 연결되지 않음")
        return await end_call(peer)
    await run(screenshot, "locked-call")
    state = await sample(peer, 10)
    expect("잠금 화면에서 받아도 마이크 동작", carried(state), state)
    await run(sh, "input keyevent KEYCODE_HOME")
    await asyncio.sleep(8)
    state = await sample(peer, 20)
    expect("잠금 화면에서 받고 화면을 벗어나도 마이크 유지", carried(state), state)
    await end_call(peer)


async def toggle_speaker(label):
    """스피커 버튼을 두 번 눌러 처음, 켠 뒤, 끈 뒤의 소리 장치를 돌려준다."""
    routes = [await run(voice_route)]
    for _ in range(2):
        if not await tap(label):
            return routes
        await asyncio.sleep(3)
        routes.append(await run(voice_route))
    return routes


async def check_speaker(peer):
    """에뮬레이터에는 스피커만 있어 소리 장치는 바뀌지 않는다. 버튼을 눌러도 통화가 이어지는지만 본다."""
    await unlock()
    await open_app(peer)
    await peer.ring()
    if await answer(peer, "speaker"):
        routes = await toggle_speaker("스피커")
        expect("인터넷 통화 스피커 버튼", len(routes) == 3, routes)
    else:
        expect("인터넷 통화 스피커 버튼", False, "통화가 연결되지 않음")
    await end_call(peer)

    await run(sh, f"cmd role add-role-holder android.app.role.DIALER {PKG}")
    await run(adb, "emu", "gsm", "call", "5550100")
    await asyncio.sleep(5)
    if await tap("통화 받기"):
        await asyncio.sleep(4)
        routes = await toggle_speaker("스피커폰")
        await run(screenshot, "phone-call")
        expect("일반 전화 스피커 버튼", len(routes) == 3 and await run(pid), routes)
    else:
        expect("일반 전화 스피커 버튼", False, "전화를 받지 못함")
    await run(adb, "emu", "gsm", "cancel", "5550100")
    await asyncio.sleep(3)
    await run(sh, f"cmd role remove-role-holder android.app.role.DIALER {PKG}")


async def check_denied_mic(peer):
    await run(sh, f"pm revoke {PKG} android.permission.RECORD_AUDIO")
    await asyncio.sleep(2)
    await run(adb, "logcat", "-b", "crash", "-c")
    await unlock()
    await run(sh, f"am start -W -n {PKG}/.SettingsActivity")
    await run(sh, f"am start-foreground-service -n {PKG}/.CallListeningService")
    end = time.time() + 40
    while not peer.listeners and time.time() < end:
        await asyncio.sleep(1)
    before = await run(pid)
    accepted = peer.accepted
    await lock()
    await peer.ring()
    tapped = await tap("응답")
    await asyncio.sleep(10)
    state = {"pid_before": before, "pid_after": await run(pid), "tapped": tapped,
             "accepted": peer.accepted - accepted, "service_types": await run(service_types),
             "crashes": (await run(crashes))[:5]}
    expect("마이크 권한이 없어도 앱이 종료되지 않음",
           before and before == state["pid_after"] and state["accepted"] == 1 and not state["crashes"], state)
    await end_call(peer)


async def capture_screens():
    """시스템 바까지 보이는 화면을 라이트와 다크, 제스처와 3버튼으로 찍는다. 수정 전후 결과를 픽셀로 비교할 때 쓴다."""
    demo = "am broadcast -a com.android.systemui.demo -e command"
    await run(sh, "settings put global sysui_demo_allowed 1")
    for theme in ("no", "yes"):
        await run(sh, f"cmd uimode night {theme}")
        for navigation in ("gestural", "threebutton"):
            await run(sh, f"cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.{navigation}")
            await asyncio.sleep(5)
            for command in ("enter", "clock -e hhmm 1200", "notifications -e visible false",
                            "battery -e level 100 -e plugged false", "network -e wifi show -e level 4"):
                await run(sh, f"{demo} {command}")
            for activity in SCREENS:
                await run(sh, f"am start -W -S -n {PKG}/.{activity}")
                await asyncio.sleep(3)
                await run(screenshot, f"screen-{activity}-{'dark' if theme == 'yes' else 'light'}-{navigation}")
    await run(sh, f"{demo} exit")
    await run(sh, "cmd uimode night no")
    await run(sh, "cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural")
    await asyncio.sleep(5)


async def main():
    out.mkdir(parents=True, exist_ok=True)
    sdk = int(sh("getprop ro.build.version.sdk"))
    record("기기", {"sdk": sdk, "release": sh("getprop ro.build.version.release_or_codename"),
                   "fingerprint": sh("getprop ro.build.fingerprint"), "page_size": sh("getconf PAGE_SIZE")})
    peer = Peer()
    await peer.app()
    await run(set_up)
    try:
        # 켠 직후에는 시스템이 셀룰러를 끊으면서 통화 길이 바뀔 수 있는데, aiortc는 새 길로 옮기지 못한다. 길이 바뀌는 경우는 reconnect.py가 본다.
        await run(sh, "svc data disable")
        await unlock()
        await check_registration(peer)
        await capture_screens()
        await check_background_mic(peer)
        await run(sh, f"locksettings set-pin {PIN}")
        await check_wake(peer, sdk)
        await check_locked_answer(peer)
        await check_speaker(peer)
        expect("시험 중 앱 종료 없음", not await run(crashes), (await run(crashes))[:5])
        await check_denied_mic(peer)
    finally:
        (out / "logcat.txt").write_text(adb("logcat", "-d"))
        (out / "results.json").write_text(json.dumps(results, ensure_ascii=False, indent=2))
    print(f"실패 {len(failures)}건", *failures, sep="\n  ")
    sys.exit(bool(failures))


if __name__ == "__main__":
    print("서버 포트", PORT)
    asyncio.run(main())
