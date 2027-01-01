"""일반 전화 받기만 두 APK로 번갈아 시험한다. 사용법: compare_phone.py <A APK> <결과 폴더> <B APK> <먼저 할 쪽 A|B> <횟수>"""
import asyncio
import json
import sys
import time

import run as check
from run import PIN, PKG, adb, answer, end_call, open_app, out, register, run, sh, tap, unlock
from server import Peer

apks = {"A": sys.argv[1], "B": sys.argv[3]}
order = ["A", "B"] if sys.argv[4] == "A" else ["B", "A"]
rounds = int(sys.argv[5])


async def once(peer, side, index):
    """run.py의 check_speaker와 같은 순서: 인터넷 통화, 기본 전화 앱 지정, 일반 전화 받기."""
    check.apk = apks[side]
    await run(check.set_up)
    await run(sh, "svc data disable")
    await unlock()
    await register()
    await open_app(peer)
    await peer.ring()
    voip = await answer(peer, f"{index}-{side}")
    if voip:
        await check.toggle_speaker("스피커")
    await end_call(peer)
    await run(adb, "logcat", "-b", "all", "-c")
    await run(sh, f"cmd role add-role-holder android.app.role.DIALER {PKG}")
    await run(adb, "emu", "gsm", "call", "5550100")
    await asyncio.sleep(5)
    tapped = await tap("통화 받기")
    await asyncio.sleep(4)
    states = (await run(adb, "emu", "gsm", "list")).splitlines()
    log = await run(adb, "logcat", "-d", "-b", "main,system")
    missed = "ANSWERED(ANSWERED) -> DISCONNECTED" in log
    active = "-> ACTIVE" in log
    lines = [line for line in log.splitlines()
             if any(tag in line for tag in ("WebRtcManager", "CallSignalingManager", "CallConnector"))]
    await run(adb, "emu", "gsm", "cancel", "5550100")
    await asyncio.sleep(3)
    await run(sh, f"cmd role remove-role-holder android.app.role.DIALER {PKG}")
    ok = tapped and active and not missed
    if not ok:
        (out / f"{index}-{side}.txt").write_text(await run(adb, "logcat", "-d", "-b", "main,system,radio"))
    row = {"index": index, "side": side, "ok": ok, "tapped": tapped, "missed": missed, "voip": voip,
           "modem": states[:2], "app_call_logs": lines[:5]}
    print("ROW", json.dumps(row, ensure_ascii=False), flush=True)
    return row


async def main():
    out.mkdir(parents=True, exist_ok=True)
    peer = Peer()
    await peer.app()
    rows = []
    for number in range(rounds):
        for side in order:
            try:
                rows.append(await once(peer, side, len(rows)))
            except Exception as error:  # 준비 단계의 실패는 비교에서 뺀다.
                rows.append({"index": len(rows), "side": side, "ok": None, "error": repr(error)[:300]})
                print("ROW", json.dumps(rows[-1], ensure_ascii=False), flush=True)
    (out / "rows.json").write_text(json.dumps(rows, ensure_ascii=False, indent=2))


asyncio.run(main())
