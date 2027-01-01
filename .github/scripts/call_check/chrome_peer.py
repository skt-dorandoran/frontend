"""실제 시그널링 서버에 붙는 상대방. 음성은 Chrome이 주고받는다. ICE를 다시 시작할 수 있어 재연결 시험에 쓴다."""
import asyncio
import base64
import hashlib
import hmac
import json
import time
import uuid

from aiohttp import ClientSession, WSMsgType, web

SECRET = "call-check-" + "x" * 32  # 시험용 서버에서만 쓰는 값
ROOM = "dorandoran-room"
API_PORT = 8765
APP_PORT = 8080  # 앱이 접속하는 중계. 여기서 앱의 시그널링만 끊는다.
SERVER_PORT = 8090

PAGE = """
window.begin = () => {
  const pc = window.pc = new RTCPeerConnection();
  const audio = window.audio ??= new AudioContext();
  const tone = audio.createOscillator(), out = audio.createMediaStreamDestination();
  tone.connect(out); tone.start();
  pc.addTrack(out.stream.getTracks()[0], out.stream);
  pc.ontrack = e => { const a = new Audio(); a.srcObject = e.streams[0]; a.muted = true; a.play(); };
  pc.onicecandidate = e => e.candidate && pySend({type: 'ice', candidate: {candidate: e.candidate.candidate,
    sdpMid: e.candidate.sdpMid, sdpMLineIndex: e.candidate.sdpMLineIndex}});
  pc.oniceconnectionstatechange = () => pyState(pc.iceConnectionState);
};
window.offer = async restart => {
  await pc.setLocalDescription(await pc.createOffer({iceRestart: restart}));
  pySend({type: 'offer', offer: {type: 'offer', sdp: pc.localDescription.sdp}});
};
window.receive = async m => {
  if (m.type === 'offer') {
    await pc.setRemoteDescription(m.offer);
    await pc.setLocalDescription(await pc.createAnswer());
    pySend({type: 'answer', answer: {type: 'answer', sdp: pc.localDescription.sdp}});
  } else if (m.type === 'answer') await pc.setRemoteDescription(m.answer);
  else if (m.type === 'ice') await pc.addIceCandidate(m.candidate).catch(() => {});
};
window.stats = async () => {
  const r = {received: 0, sent: 0, lost: 0};
  (await pc.getStats()).forEach(s => {
    if (s.type === 'inbound-rtp') { r.received = s.packetsReceived; r.lost = s.packetsLost; }
    if (s.type === 'outbound-rtp') r.sent = s.packetsSent;
  });
  return r;
};
null;  // 마지막 값이 함수면 evaluate가 실행해 버린다.
"""


def token(device):
    part = lambda value: base64.urlsafe_b64encode(json.dumps(value).encode()).rstrip(b"=")
    body = part({"alg": "HS256", "typ": "JWT"}) + b"." + part({"sub": device, "exp": int(time.time()) + 86400})
    sign = base64.urlsafe_b64encode(hmac.new(SECRET.encode(), body, hashlib.sha256).digest()).rstrip(b"=")
    return (body + b"." + sign).decode()


class Relay:
    """앱과 시그널링 서버 사이의 TCP 중계. refuse면 연결을 끊고 거절하고, hold면 끊지 않고 전달만 멈춘다.

    freeze는 지금 있는 연결만 끊지 않고 죽인다. 보낸 것은 사라지고 새 연결은 정상이다.
    """

    def __init__(self):
        self.mode = "pass"
        self.pairs = set()
        self.frozen = set()
        self.opened = 0

    async def start(self):
        await asyncio.start_server(self.accept, "0.0.0.0", APP_PORT)

    def set(self, mode):
        self.mode = mode
        if mode == "refuse":
            for writer in list(self.pairs):
                writer.transport.abort()

    def freeze(self):
        self.frozen |= self.pairs

    async def accept(self, reader, writer):
        if self.mode == "refuse":
            writer.transport.abort()
            return
        self.opened += 1
        up_reader, up_writer = await asyncio.open_connection("127.0.0.1", SERVER_PORT)
        self.pairs |= {writer, up_writer}

        async def copy(source, target):
            try:
                while data := await source.read(65536):
                    while self.mode == "hold":
                        await asyncio.sleep(0.1)
                    if target in self.frozen:
                        continue
                    target.write(data)
                    await target.drain()
            except OSError:
                pass
            finally:
                self.pairs.discard(target)
                self.frozen.discard(target)
                target.close()

        await asyncio.gather(copy(reader, up_writer), copy(up_reader, writer))


class ChromePeer:
    """recover가 참이면 앱처럼 끊긴 통화를 다시 잇는다."""

    def __init__(self, page):
        self.page = page
        self.recover = True
        self.role = None
        self.call_id = None
        self.ws = None
        self.ice = "new"
        self.events = []
        self.accept_calls = True
        self.negotiate = True  # 거짓이면 전화를 걸고 받기만 하고 offer와 answer를 보내지 않는다.
        self.connected = asyncio.Event()
        self.ended = asyncio.Event()
        self.ringing = None

    def note(self, text):
        self.events.append((round(time.time(), 2), text))

    async def start(self):
        app = web.Application()
        app.router.add_post("/api/v1/auth/register", self.token)
        app.router.add_post("/api/v1/auth/refresh", self.token)
        app.router.add_get("/api/v1/call/ice-servers", self.ice_servers)
        runner = web.AppRunner(app)
        await runner.setup()
        await web.TCPSite(runner, "0.0.0.0", API_PORT).start()
        await self.page.expose_function("pySend", self.from_page)
        await self.page.expose_function("pyState", self.on_ice)
        await self.page.evaluate(PAGE)
        asyncio.create_task(self.signaling())
        while not self.ws:
            await asyncio.sleep(0.2)

    async def token(self, _):
        return web.json_response({"accessToken": token("app"), "expiresIn": 86400})

    async def ice_servers(self, _):
        return web.json_response({"iceServers": [], "expiresIn": 3600})

    async def signaling(self):
        async with ClientSession() as session:
            while True:
                try:
                    async with session.ws_connect(f"ws://127.0.0.1:{SERVER_PORT}/",
                                                  headers={"Authorization": f"Bearer {token('peer')}"}) as ws:
                        await ws.send_json({"type": "subscribe", "roomId": ROOM})
                        if self.call_id:
                            await ws.send_json({"type": "join", "roomId": ROOM, "callId": self.call_id,
                                                "role": self.role, "rejoin": True})
                        self.ws = ws
                        async for message in ws:
                            if message.type == WSMsgType.TEXT:
                                await self.receive(json.loads(message.data))
                except OSError as error:
                    self.note(f"signaling {error}")
                self.ws = None
                await asyncio.sleep(1)

    async def from_page(self, message):
        await self.send(**message)

    async def send(self, **message):
        if self.ws and self.call_id:
            await self.ws.send_json({"roomId": ROOM, "callId": self.call_id, **message})

    async def receive(self, message):
        kind = message["type"]
        if kind == "incoming":
            self.ringing = message["callId"]
            if self.accept_calls:
                await self.answer()
        elif message.get("callId") != self.call_id:
            return
        elif not self.negotiate and kind in ("callee_joined", "offer", "answer", "ice"):
            self.note(f"signaling <- {kind} (무시)")
        elif kind == "callee_joined":
            await asyncio.sleep(1)  # 앱이 PeerConnection을 만들 시간을 준다.
            await self.page.evaluate("offer(false)")
        elif kind in ("offer", "answer", "ice"):
            if kind != "ice":
                self.note(f"signaling <- {kind}")
            await self.page.evaluate("m => receive(m)", message)
        elif kind in ("hangup", "rejected"):
            self.note(f"signaling <- {kind}")
            self.ended.set()

    def reset(self):
        self.ice = "new"
        self.events = []
        self.connected.clear()
        self.ended.clear()

    async def on_ice(self, state):
        self.note(f"ice {state}")
        self.ice = state
        if state in ("connected", "completed"):
            self.connected.set()
        elif state in ("disconnected", "failed") and self.role == "caller" and self.recover:
            asyncio.create_task(self.restart(self.call_id))

    async def restart(self, call_id):
        for _ in range(6):
            await asyncio.sleep(1)
            if self.call_id != call_id or self.ice in ("connected", "completed") or self.ended.is_set():
                return
            self.note("ice restart")
            await self.page.evaluate("offer(true)")
            await asyncio.sleep(4)

    async def answer(self):
        self.role, self.call_id = "callee", self.ringing
        self.reset()
        await self.page.evaluate("begin()")
        await self.send(type="accept")

    async def ring(self):
        self.role, self.call_id = "caller", str(uuid.uuid4())
        self.reset()
        await self.page.evaluate("begin()")
        await self.send(type="call", callerNumber="01000000000", calleeNumber="")

    async def stats(self):
        return await self.page.evaluate("window.pc ? stats() : ({received: 0, sent: 0, lost: 0})")

    async def packets(self):
        return (await self.stats())["received"]

    async def hangup(self):
        await self.send(type="hangup")
        self.call_id = None
        await self.page.evaluate("window.pc && pc.close()")
