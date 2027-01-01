"""양쪽이 말하는 통화에서 자막과 자막을 쓰는 기능을 본다.

사용법: captions.py <debug APK> <결과 폴더> <음성 폴더> [긴 통화 분]

음성 폴더에는 16kHz 한 채널 WAV와 `파일 이름, 빈칸, 글`을 적은 trans.txt가 있다.
상대방 말은 WebRTC로, 내 말은 에뮬레이터의 마이크에 gRPC(-grpc 8554)로 넣는다.
"""
import asyncio
import fractions
import json
import os
import pathlib
import re
import sys
import time
import wave

import av
import emulator_controller_pb2 as pb
import emulator_controller_pb2_grpc as pb_grpc
import grpc
import numpy as np
from aiortc.mediastreams import MediaStreamTrack

import run as check
from run import PKG, adb, expect, failures, out, record, results, run, screenshot, sh, tap
from server import Peer

RATE = 16000
STEP = RATE // 50
speech = pathlib.Path(sys.argv[3])
minutes = float(sys.argv[4]) if len(sys.argv) > 4 else 0
WAVS = dict(line.split(" ", 1) for line in (speech / "trans.txt").read_text().splitlines() if line.strip())


def pcm(name):
    """전화기에 대고 말하는 크기(RMS 0.1)로 맞춘 음성. 데이터의 음성은 이보다 훨씬 작은 것이 많다."""
    with wave.open(str(speech / name)) as w:
        samples = np.frombuffer(w.readframes(w.getnframes()), np.int16) / 32768
    loud = samples * 0.1 / np.sqrt(np.mean(samples ** 2))
    return (np.tanh(loud) * 32767).astype(np.int16).tobytes()


class Speaker:
    async def chat(self, names):
        for name in names:
            await self.say(name)


class Voice(Speaker):
    """넣은 음성을 20ms씩 내주고 나머지는 무음으로 채운다."""

    def __init__(self):
        self.left = b""

    async def say(self, name):
        self.left = pcm(name)
        while self.left:
            await asyncio.sleep(0.02)

    def step(self):
        chunk, self.left = self.left[:STEP * 2], self.left[STEP * 2:]
        return chunk.ljust(STEP * 2, b"\0")


class VoiceTrack(MediaStreamTrack):
    kind = "audio"

    def __init__(self, voice):
        super().__init__()
        self.voice, self.count, self.began = voice, 0, None

    async def recv(self):
        self.began = self.began or time.time()
        await asyncio.sleep(max(0, self.began + self.count * 0.02 - time.time()))
        frame = av.AudioFrame(format="s16", layout="mono", samples=STEP)
        frame.planes[0].update(self.voice.step())
        frame.sample_rate, frame.pts, frame.time_base = RATE, self.count * STEP, fractions.Fraction(1, RATE)
        self.count += 1
        return frame


class Microphone(Speaker):
    """에뮬레이터의 마이크. 녹음이 시작되기 전에 연 흐름은 무음으로 들어가서 말할 때마다 새로 연다."""

    async def say(self, name):
        form = pb.AudioFormat(samplingRate=RATE, channels=pb.AudioFormat.Mono, format=pb.AudioFormat.AUD_FMT_S16,
                              mode=pb.AudioFormat.MODE_REAL_TIME)
        data = pcm(name)

        async def packets():
            began = time.time()
            for at in range(0, len(data), STEP * 2):
                await asyncio.sleep(max(0, began + at / 2 / RATE - time.time()))
                yield pb.AudioPacket(format=form, audio=data[at:at + STEP * 2])

        async with grpc.aio.insecure_channel("localhost:" + os.environ.get("GRPC_PORT", "8554")) as channel:
            await pb_grpc.EmulatorControllerStub(channel).injectAudio(packets())


async def microphone_level(mine, name):
    """앱 없이 에뮬레이터의 마이크를 바로 녹음한 크기(0~1). 녹음하지 못하면 None."""
    path = "/data/local/tmp/mic.wav"
    await run(sh, f"rm -f {path}")
    recording = asyncio.create_task(run(sh, f"timeout 8 tinycap {path} -D 0 -d 0 -c 1 -r 16000 -b 16"))
    await asyncio.sleep(1)
    await mine.say(name)
    record("앱 없이 마이크 녹음", await recording)
    await run(adb, "pull", path, str(out / "mic.wav"))
    try:
        samples = np.frombuffer((out / "mic.wav").read_bytes()[44:], np.int16)
    except (FileNotFoundError, ValueError):
        return None
    return round(float(np.abs(samples.astype(int)).max()) / 32768, 3) if len(samples) > RATE else None


def log(kind, label, since):
    """자막 로그가 나온 시각. 기기 시계를 쓴다."""
    lines = adb("logcat", "-d", "-v", "epoch", "LiveCaptions:*", "*:S").splitlines()
    return [float(line.split()[0]) for line in lines if f"[{label}] {kind}" in line and float(line.split()[0]) >= since]


def clock():
    for _ in range(5):  # adb를 여러 개 함께 부르면 가끔 빈 답이 온다.
        if answer := sh("date +%s.%N"):
            return float(answer)
        time.sleep(0.1)
    raise RuntimeError("기기 시각을 읽지 못함")


def shown():
    sh("uiautomator dump /sdcard/ui.xml")
    return " ".join(re.findall(r'text="([^"]+)"', sh("cat /sdcard/ui.xml")))


def letters(text):
    return "".join(c for c in text if c.isalnum())


def delays(since):
    """말한 뒤 글이 나올 때까지 걸린 시간(초). 누가 말했는지와, 문장의 첫 글(first)인지 확정(sentence)인지로 나눈다."""
    found = {}
    for line in adb("logcat", "-d", "-v", "epoch", "LiveCaptions:*", "*:S").splitlines():
        m = re.search(r"\[(\w+)\] (first|sentence): .*delayMs=(\d+)", line)
        if m and float(line.split()[0]) >= since:
            found.setdefault(f"{m[1]} {m[2]}", []).append(int(m[3]) / 1000)
    return {key: {"개수": len(v), "중앙": sorted(v)[len(v) // 2], "가장 김": max(v)} for key, v in found.items()}


def close_to(heard, name):
    """받아쓰기가 조금 틀려도 같은 문장인지 본다. 이어진 세 글자가 절반 넘게 나오면 같은 문장이다."""
    want, heard = letters(WAVS[name]), letters(heard)
    parts = [want[i:i + 3] for i in range(len(want) - 2)]
    return sum(part in heard for part in parts) * 2 > len(parts)


async def until(test, timeout=20):
    end = time.time() + timeout
    while time.time() < end:
        if found := await test():
            return found
        await asyncio.sleep(0.5)
    return None


async def talk(voice, label, name):
    """말하는 동안 침묵이 잡히지 않는지, 말이 끝나고 몇 초 뒤에 문장이 확정되는지."""
    began = await run(clock)
    await voice.say(name)
    ended = await run(clock)
    await asyncio.sleep(2.5)
    final = await until(lambda: run(lambda: [t for t in log("sentence", label, began)]), 20)
    silences = [t for t in await run(log, "silence", label, began + 0.5) if t < ended]
    return {"확정까지": round(final[-1] - ended, 2) if final else None, "말하는 중 침묵": len(silences)}


def memory():
    m = re.search(r"TOTAL PSS:\s+(\d+)", sh(f"dumpsys meminfo {PKG}"))
    return int(m[1]) // 1024 if m else None


async def main():
    out.mkdir(parents=True, exist_ok=True)
    theirs, mine = Voice(), Microphone()
    peer = Peer()
    peer.make_track = lambda: VoiceTrack(theirs)
    await peer.app()
    await run(check.set_up)
    await run(sh, "settings put system screen_off_timeout 3600000")
    await run(sh, "logcat -G 16M; logcat -c")
    names = list(WAVS)
    try:
        await run(sh, "svc data disable")
        await check.unlock()
        await check.register()
        level = await microphone_level(mine, names[3])
        # 앱과 상관없이 마이크가 무음인 에뮬레이터에서는 내 말을 시험할 수 없다. 통과로 치지 않고 못 했다고 남긴다.
        mic_works = level is None or level > 0.01
        record("에뮬레이터 마이크", {"크기": level, "내 말 시험": "함" if mic_works else "못 함"})
        await check.open_app(peer)
        record("통화 전 메모리(MB)", await run(memory))
        started = await run(clock)
        await peer.ring()
        if not await check.answer(peer, "captions"):
            raise RuntimeError("통화가 연결되지 않음")
        silence = await until(lambda: run(log, "silence", "remote", started))
        expect("양쪽이 조용하면 침묵을 알아차림", silence, len(silence or []))

        for name in names[:2]:
            result = await talk(theirs, "remote", name)
            text = await run(shown)
            expect(f"상대방 말이 자막으로 나옴 {name}", close_to(text, name) and not result["말하는 중 침묵"],
                   {**result, "화면": text[:200]})
        if mic_works:
            for attempt in range(1, 4):
                peer.loudest = 0
                await mine.say(names[3])
                await asyncio.sleep(3)
                if peer.loudest > 0.05:
                    break
            expect("내 말이 마이크로 들어가 상대방에게 들림", peer.loudest > 0.05, {"크기": round(peer.loudest, 3), "시도": attempt})

        both = await asyncio.gather(talk(theirs, "remote", names[2]), talk(mine, "local", names[3]))
        expect("함께 말해도 받아씀", all(r["확정까지"] is not None for r in both[:1 + mic_works]), both)

        await tap("추천 새로고침")
        asked = await until(lambda: asyncio.sleep(0, [r for p, r in peer.requests if p.endswith("generate-response")]))
        history = json.dumps(asked[-1], ensure_ascii=False) if asked else ""
        expect("추천 답변에 자막이 들어감", close_to(history, names[2]) and (close_to(history, names[3]) or not mic_works), history)
        expect("추천 답변이 화면에 나옴", "첫째 추천입니다" in await run(shown), None)

        await tap("AI 보정")
        await asyncio.sleep(1)
        await talk(mine, "local", names[0])
        text = await run(shown)
        await run(screenshot, "correction")
        if mic_works:
            expect("AI 보정에 내 말이 나옴", close_to(text, names[0]), text[:200])
        await tap("닫기", 5)

        await tap("텍스트 통화")
        await asyncio.sleep(2)
        before = await run(shown)
        await talk(theirs, "remote", names[1])
        await talk(mine, "local", names[2])
        text = await run(shown)
        await run(screenshot, "text-call")
        mine_shown = close_to(text, names[2]) and text.count("없습니다") > before.count("없습니다")
        expect("텍스트 통화에 말이 나옴", close_to(text, names[1]) and (mine_shown or not mic_works), text[:400])

        since = await run(clock)
        await asyncio.gather(*(speak(names[at:] + names[:at]) for speak, at in ((theirs.chat, 0), (mine.chat, 1))))
        await asyncio.sleep(5)
        record("쉬지 않고 겹쳐 말할 때 늦은 정도(초)", await run(delays, since))
        expect("겹쳐 말해도 빠진 말이 없음", not await run(log, "skipped", "remote", since), None)

        since = await run(clock)
        await long_call(peer, theirs, mine, names, mic_works)
        record("번갈아 말할 때 늦은 정도(초)", await run(delays, since))
        expect("자막을 쓸 수 없다는 안내가 나오지 않음", "자막을 쓸 수 없어요" not in await run(shown), None)
        await check.end_call(peer)
        await asyncio.sleep(2)
        record("통화 뒤 메모리(MB)", await run(memory))
        crashes = await run(check.crashes)
        expect("시험 중 앱 종료 없음", not crashes, crashes[:5])
    finally:
        text = adb("logcat", "-d")
        (out / "logcat.txt").write_text(text)
        record("자막 상태", [l.split("LiveCaptions: ", 1)[1] for l in text.splitlines()
                          if "LiveCaptions: " in l and ("audioSec" in l or "loaded" in l or "skipped" in l or "unavailable" in l)])
        (out / "results.json").write_text(json.dumps(results, ensure_ascii=False, indent=2))
    print(f"실패 {len(failures)}건", *failures, sep="\n  ")
    sys.exit(bool(failures))


async def long_call(peer, theirs, mine, names, mic_works):
    """번갈아 말하면서 자막이 밀리거나 메모리가 늘지 않는지 본다."""
    rows, end, turn = [], time.time() + minutes * 60, 0
    while time.time() < end:
        voice, label = ((theirs, "remote"), (mine, "local"))[turn % 2 if mic_works else 0]
        row = await talk(voice, label, names[turn % len(names)])
        rows.append({"초": round(time.time() - end + minutes * 60), "누구": label, **row, "메모리": await run(memory)})
        print(rows[-1], flush=True)
        turn += 1
    if not rows:
        return
    await run(screenshot, "long-call")
    waits = sorted(r["확정까지"] for r in rows if r["확정까지"] is not None)
    (out / "long.json").write_text(json.dumps(rows, ensure_ascii=False, indent=1))
    record("긴 통화 확정까지(초)", {"문장": len(rows), "중앙": waits[len(waits) // 2], "가장 김": waits[-1]} if waits else None)
    expect("긴 통화 내내 자막이 나옴", len(waits) == len(rows), len(rows) - len(waits))
    expect("말하는 중에 침묵으로 잡히지 않음", not sum(r["말하는 중 침묵"] for r in rows), None)
    quarter = max(1, len(rows) // 4)
    mean = lambda part: sum(r["메모리"] for r in part) / len(part)
    first, last = mean(rows[:quarter]), mean(rows[-quarter:])
    expect("메모리가 계속 늘지 않음", last < first + 60, {"처음": round(first), "끝": round(last)})
    packets = await check.sample(peer, 5)
    expect("긴 통화 뒤에도 음성이 오감", check.carried(packets), packets)


asyncio.run(main())
