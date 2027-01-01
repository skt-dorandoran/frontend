"""통화 시험용 가짜 백엔드, 시그널링 서버, 상대방. 실제 서버와 계정은 쓰지 않는다."""
import array
import asyncio
import json
import os
import uuid

from aiohttp import WSMsgType, web
from aiortc import RTCConfiguration, RTCPeerConnection, RTCSessionDescription
from aiortc.mediastreams import AudioStreamTrack, MediaStreamError
from aiortc.sdp import candidate_from_sdp

PORT = int(os.environ.get("CALL_CHECK_PORT", 8765))


class Peer:
    """앱에 전화를 걸고 앱이 보낸 소리의 RTP 패킷 수를 센다."""

    def __init__(self):
        self.listeners = []
        self.connected = asyncio.Event()
        self.pc = None
        self.call_id = None
        self.accepted = 0
        self.answered = False
        self.make_track = AudioStreamTrack
        self.loudest = 0  # 앱이 보낸 소리 가운데 가장 큰 값(0~1). 쓰는 쪽에서 0으로 되돌린다.
        self.listening = None
        self.registrations = []  # 앱이 기기를 등록하며 보낸 내용
        self.requests = []  # AI 기능이 보낸 (경로, 내용)

    async def app(self):
        app = web.Application()
        app.router.add_post("/api/v1/auth/register", self.register)
        app.router.add_post("/api/v1/auth/refresh", self.token)
        app.router.add_get("/api/v1/call/ice-servers", self.ice_servers)
        app.router.add_post("/api/v1/ai/generate-response", self.suggest)
        app.router.add_post("/api/v1/ai/correct-speech", self.correct)
        app.router.add_get("/signaling", self.signaling)
        runner = web.AppRunner(app)
        await runner.setup()
        await web.TCPSite(runner, "0.0.0.0", PORT).start()

    async def register(self, request):
        self.registrations.append(await request.text())
        return await self.token(request)

    async def token(self, _):
        return web.json_response({"accessToken": "test-token", "expiresIn": 86400})

    async def ice_servers(self, _):
        return web.json_response({"iceServers": [], "expiresIn": 3600})

    async def suggest(self, request):
        self.requests.append((request.path, await request.json()))
        return web.json_response({"callId": "", "responses": [
            {"id": "1", "text": "첫째 추천입니다", "tone": "", "priority": 1},
            {"id": "2", "text": "둘째 추천입니다", "tone": "", "priority": 2}]})

    async def correct(self, request):
        data = await request.json()
        self.requests.append((request.path, data))
        return web.json_response({"callId": data["callId"], "rawText": data["rawText"],
                                  "correctedText": "고친 문장입니다"})

    async def signaling(self, request):
        ws = web.WebSocketResponse()
        await ws.prepare(request)
        async for message in ws:
            if message.type != WSMsgType.TEXT:
                continue
            data = json.loads(message.data)
            await self.on_message(ws, data)
        if ws in self.listeners:
            self.listeners.remove(ws)
        return ws

    async def on_message(self, ws, data):
        kind = data.get("type")
        if kind == "subscribe":
            self.listeners.append(ws)
        elif data.get("callId") != self.call_id:
            return
        elif kind == "accept":
            # 앱은 연결될 때까지 수락을 거듭 보낸다. 실제 서버처럼 한 번만 처리한다.
            if self.answered:
                return
            self.answered = True
            self.accepted += 1
            await self.offer()
        elif kind == "answer" and self.pc:
            await self.pc.setRemoteDescription(RTCSessionDescription(data["answer"]["sdp"], "answer"))
        elif kind == "ice" and self.pc and self.pc.remoteDescription:
            raw = data["candidate"]
            candidate = candidate_from_sdp(raw["candidate"].removeprefix("candidate:"))
            candidate.sdpMid, candidate.sdpMLineIndex = raw["sdpMid"], raw["sdpMLineIndex"]
            await self.pc.addIceCandidate(candidate)

    async def send(self, **data):
        for ws in list(self.listeners):
            await ws.send_json({"roomId": "", **data, "callId": self.call_id})

    async def ring(self):
        self.call_id = str(uuid.uuid4())
        self.answered = False
        self.connected.clear()
        await self.send(type="incoming", callerNumber="01000000000")

    async def offer(self):
        self.pc = pc = RTCPeerConnection(RTCConfiguration(iceServers=[]))

        @pc.on("track")
        def on_track(track):
            self.listening = asyncio.create_task(self.listen(track))

        @pc.on("connectionstatechange")
        def on_state():
            if pc.connectionState == "connected":
                self.connected.set()

        pc.addTrack(self.make_track())
        await asyncio.sleep(1)  # 앱이 PeerConnection을 만들 시간을 준다.
        await pc.setLocalDescription(await pc.createOffer())
        await self.send(type="offer", offer={"type": "offer", "sdp": pc.localDescription.sdp})

    async def listen(self, track):
        try:
            while True:
                frame = await track.recv()
                size = frame.samples * len(frame.layout.channels) * 2
                samples = array.array("h", bytes(frame.planes[0])[:size])
                self.loudest = max(self.loudest, max(samples) / 32768, -min(samples) / 32768)
        except MediaStreamError:
            pass

    async def packets(self):
        if not self.pc:
            return 0
        stats = await self.pc.getStats()
        return sum(s.packetsReceived for s in stats.values() if s.type == "inbound-rtp")

    async def hangup(self):
        await self.send(type="hangup")
        if self.pc:
            await self.pc.close()
            self.pc = None
