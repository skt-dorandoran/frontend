package org.duckdns.dorandoran.callaiassistant.auth

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.duckdns.dorandoran.callaiassistant.stt.RealtimeTranscribeWsClient
import org.duckdns.dorandoran.callaiassistant.ui.screens.accessCodeError
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneApi
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneTtsApi
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceNotOwnedException
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class AuthTest {
    private class MemoryStore(var saved: AuthToken? = null) : TokenStore {
        override fun load() = saved
        override fun save(token: AuthToken) { saved = token }
        override fun clear() { saved = null }
    }

    private val backend = MockWebServer()
    private val other = MockWebServer()
    private val plain = OkHttpClient()
    private var nowMs = 0L

    @After
    fun tearDown() {
        backend.shutdown()
        other.shutdown()
    }

    private fun url(server: MockWebServer) = server.url("/").toString().trimEnd('/')

    private fun repository(store: TokenStore) =
        AuthRepository(store, AuthApi(plain, url(backend)) { nowMs }) { nowMs }

    /** [ageRatio]만큼 유효 기간이 지난 토큰이 저장된 상태 */
    private fun registered(ageRatio: Double = 0.0): AuthRepository {
        nowMs = (LIFETIME_MS * ageRatio).toLong()
        return repository(MemoryStore(AuthToken("old", 0, LIFETIME_MS)))
    }

    private fun client(auth: AuthRepository, onRefresh: () -> Unit = {}): OkHttpClient =
        plain.newBuilder()
            .addInterceptor(AuthInterceptor(auth, listOf(url(backend), url(backend).replace("http:", "ws:")), onRefresh))
            .build()

    private fun tokenResponse(value: String = "new") = MockResponse()
        .setBody("""{"accessToken":"$value","tokenType":"Bearer","expiresIn":${LIFETIME_MS / 1000}}""")

    private fun get(client: OkHttpClient, url: String): Int =
        client.newCall(Request.Builder().url(url).build()).execute().use { it.code }

    @Test
    fun register_sendsCodeWithoutTokenAndStoresOnlyToken() {
        backend.enqueue(tokenResponse())
        val store = MemoryStore()
        val auth = repository(store)
        assertEquals(AiNotice.CODE_REQUIRED, auth.notice.value)

        assertTrue(auth.register(" code ") is AuthResult.Success)

        val request = backend.takeRequest()
        assertEquals("/api/v1/auth/register", request.path)
        assertNull(request.getHeader("Authorization"))
        assertEquals("code", JSONObject(request.body.readUtf8()).getString("accessCode"))
        assertEquals("new", store.saved?.value)
        assertEquals(LIFETIME_MS, store.saved?.expiresAtMs)
        assertEquals(AuthState.REGISTERED, auth.state.value)
        assertNull(auth.notice.value)
    }

    @Test
    fun register_distinguishesFailures() {
        val auth = repository(MemoryStore())
        backend.enqueue(MockResponse().setResponseCode(401))
        backend.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "90"))
        backend.enqueue(MockResponse().setResponseCode(500))
        backend.enqueue(MockResponse().setBody("not json"))

        val messages = List(4) { accessCodeError(auth.register("code")) }

        assertTrue(messages[0]!!.contains("맞지 않아요"))
        assertTrue(messages[1]!!.contains("2분 뒤에"))
        assertTrue(messages[2]!!.contains("서버에 연결하지 못했어요"))
        assertEquals(messages[2], messages[3])
        assertEquals(AuthState.UNREGISTERED, auth.state.value)
    }

    @Test
    fun register_reportsConnectionFailure() {
        val auth = repository(MemoryStore())
        backend.shutdown()
        assertEquals(AuthResult.Unavailable, auth.register("code"))
    }

    @Test
    fun failedReRegistration_keepsExistingToken() {
        backend.enqueue(MockResponse().setResponseCode(401))
        val auth = registered()
        auth.register("wrong")
        assertEquals("old", auth.currentToken()?.value)
        assertEquals(AuthState.REGISTERED, auth.state.value)
    }

    @Test
    fun token_isSentOnlyToBackend() {
        val client = client(registered())
        backend.enqueue(MockResponse())
        other.enqueue(MockResponse())

        get(client, url(backend) + "/api/v1/x")
        get(client, url(other) + "/api/v1/x")

        assertEquals("Bearer old", backend.takeRequest().getHeader("Authorization"))
        assertNull(other.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun token_isNotForwardedOnRedirect_andForeign401KeepsToken() {
        val auth = registered()
        backend.enqueue(MockResponse().setResponseCode(302).setHeader("Location", url(other) + "/moved"))
        other.enqueue(MockResponse().setResponseCode(401))

        assertEquals(401, get(client(auth), url(backend) + "/api/v1/x"))

        assertNull(other.takeRequest().getHeader("Authorization"))
        assertNotNull(auth.currentToken())
    }

    @Test
    fun unregistered_doesNotSendRequest() {
        val client = client(repository(MemoryStore()))
        assertThrows(AuthRequiredException::class.java) { get(client, url(backend) + "/api/v1/x") }
        assertEquals(0, backend.requestCount)
    }

    @Test
    fun http401_clearsTokenAndStopsRequests() {
        val store = MemoryStore(AuthToken("old", 0, LIFETIME_MS))
        val auth = repository(store)
        val client = client(auth)
        backend.enqueue(MockResponse().setResponseCode(401).setHeader("WWW-Authenticate", "Bearer"))

        assertEquals(401, get(client, url(backend) + "/api/v1/x"))
        assertThrows(AuthRequiredException::class.java) { get(client, url(backend) + "/api/v1/x") }

        assertEquals(1, backend.requestCount)
        assertNull(store.saved)
        assertEquals(AiNotice.CODE_REJECTED, auth.notice.value)
    }

    @Test
    fun late401ForOldToken_keepsNewToken() {
        val auth = registered()
        val old = auth.currentToken()!!
        backend.enqueue(tokenResponse())
        auth.register("code")
        auth.onTokenRejected(old)
        assertEquals("new", auth.currentToken()?.value)
    }

    @Test
    fun http403And429_keepToken() {
        val auth = registered()
        val client = client(auth)
        backend.enqueue(MockResponse().setResponseCode(403))
        backend.enqueue(MockResponse().setResponseCode(429))
        backend.enqueue(MockResponse())

        get(client, url(backend) + "/api/v1/x")
        assertNull(auth.notice.value)
        get(client, url(backend) + "/api/v1/x")
        assertEquals(AiNotice.RATE_LIMITED, auth.notice.value)
        get(client, url(backend) + "/api/v1/x")
        assertNull(auth.notice.value)
        assertEquals("old", auth.currentToken()?.value)
    }

    private fun aiError(code: String) = MockResponse().setResponseCode(503).setHeader("Retry-After", "600")
        .setBody("""{"detail":"x","code":"$code"}""")

    @Test
    fun aiFailure_showsReasonUntilAiWorksAgain() {
        for (path in listOf("/api/v1/ai/correct-speech", "/api/v1/ai/generate-response")) {
            val auth = registered()
            val client = client(auth)
            val responses = listOf(
                aiError("ai_quota_exceeded") to AiNotice.AI_QUOTA_EXCEEDED,
                MockResponse() to null,
                aiError("ai_unavailable") to AiNotice.AI_UNAVAILABLE,
                aiError("ai_rate_limited") to AiNotice.AI_UNAVAILABLE,
                MockResponse().setResponseCode(503).setBody("<html>") to AiNotice.AI_UNAVAILABLE,
                MockResponse() to null
            )
            for ((response, notice) in responses) {
                backend.enqueue(response)
                get(client, url(backend) + path)
                assertEquals(notice, auth.notice.value)
            }
            assertEquals("old", auth.currentToken()?.value)
        }
    }

    @Test
    fun aiFailure_isNotClearedByOtherRequestsAndKeepsBody() {
        val auth = registered()
        val client = client(auth)
        backend.enqueue(aiError("ai_quota_exceeded"))
        val request = Request.Builder().url(url(backend) + "/api/v1/ai/correct-speech").build()
        val body = client.newCall(request).execute().use { it.body?.string().orEmpty() }
        assertEquals("ai_quota_exceeded", JSONObject(body).getString("code"))
        backend.enqueue(MockResponse())
        get(client, url(backend) + "/api/v1/call/ice-servers")
        assertEquals(AiNotice.AI_QUOTA_EXCEEDED, auth.notice.value)

        // 자막이 안 나오는 것이 더 급한 문제라 그 안내를 먼저 보여 준다.
        auth.report(AiNotice.CAPTION_UNAVAILABLE)
        backend.enqueue(aiError("ai_quota_exceeded"))
        get(client, url(backend) + "/api/v1/ai/correct-speech")
        assertEquals(AiNotice.CAPTION_UNAVAILABLE, auth.notice.value)
    }

    @Test
    fun otherService503_isNotReportedAsAiFailure() {
        val auth = registered()
        backend.enqueue(MockResponse().setResponseCode(503))
        get(client(auth), url(backend) + "/api/v1/call/ice-servers")
        assertNull(auth.notice.value)
    }

    @Test
    fun voiceModelOfAnotherDevice_isReportedAsNotOwned() {
        val client = client(registered())
        repeat(2) { backend.enqueue(MockResponse().setResponseCode(403)) }
        assertThrows(VoiceNotOwnedException::class.java) {
            VoiceCloneTtsApi.requestWav(JSONObject(), client, url(backend))
        }
        assertEquals(
            VoiceCloneApi.DeleteResult.NOT_OWNER,
            VoiceCloneApi.deleteVoiceClone("voice", client, url(backend))
        )
    }

    @Test
    fun refresh_isRequestedOnlyAfterHalfOfLifetime() {
        var requested = 0
        repeat(2) { backend.enqueue(MockResponse()) }
        get(client(registered(0.49)) { requested++ }, url(backend) + "/api/v1/x")
        assertEquals(0, requested)
        get(client(registered(0.5)) { requested++ }, url(backend) + "/api/v1/x")
        assertEquals(1, requested)
    }

    @Test
    fun concurrentRefresh_sendsOneRequest() {
        val auth = registered(0.6)
        backend.enqueue(tokenResponse().setBodyDelay(200, TimeUnit.MILLISECONDS))
        val start = CountDownLatch(1)
        val threads = List(8) { thread { start.await(); auth.refreshIfNeeded() } }
        start.countDown()
        threads.forEach { it.join(5000) }

        assertEquals(1, backend.requestCount)
        val request = backend.takeRequest()
        assertEquals("/api/v1/auth/refresh", request.path)
        assertEquals("Bearer old", request.getHeader("Authorization"))
        assertEquals(0L, request.bodySize)
        assertEquals("new", auth.currentToken()?.value)
    }

    @Test
    fun failedRefresh_keepsTokenAndWaitsBeforeRetry() {
        val auth = registered(0.6)
        backend.enqueue(MockResponse().setResponseCode(503))
        auth.refreshIfNeeded()
        auth.refreshIfNeeded()
        assertEquals(1, backend.requestCount)
        assertEquals("old", auth.currentToken()?.value)

        nowMs += TimeUnit.MINUTES.toMillis(11)
        backend.enqueue(MockResponse().setResponseCode(401))
        auth.refreshIfNeeded()
        assertEquals(AuthState.REJECTED, auth.state.value)
    }

    @Test
    fun captionNotice_isNotReplacedByMinorNoticeAndEndsWithCall() {
        val auth = registered()
        auth.report(AiNotice.CAPTION_UNAVAILABLE)
        auth.report(AiNotice.RATE_LIMITED)
        assertEquals(AiNotice.CAPTION_UNAVAILABLE, auth.notice.value)
        auth.onCallEnded()
        assertNull(auth.notice.value)
    }

    private fun connectWebSocket(auth: AuthRepository): String? {
        val failed = CountDownLatch(1)
        var error: String? = null
        val ws = RealtimeTranscribeWsClient(
            tag = "test",
            onError = { error = it; failed.countDown() },
            baseUrl = url(backend).replace("http:", "ws:"),
            client = client(auth),
            auth = auth
        )
        ws.connect()
        assertTrue(failed.await(5, TimeUnit.SECONDS))
        // 실패 뒤에 재시도가 더 이어지지 않는지 확인한다.
        Thread.sleep(300)
        ws.disconnect()
        return error
    }

    private fun dispatch(ws: (RecordedRequest) -> MockResponse, refresh: () -> MockResponse) {
        backend.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                if (request.path == "/api/v1/auth/refresh") refresh() else ws(request)
        }
    }

    @Test
    fun webSocket_sendsTokenInHeaderOnly() {
        val opened = CountDownLatch(1)
        backend.enqueue(MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
            override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) = opened.countDown()

            // 서버도 닫아야 tearDown이 연결이 끝나기를 기다리다 실패하지 않는다.
            override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
        }))
        val auth = registered()
        val ws = RealtimeTranscribeWsClient(
            tag = "test",
            baseUrl = url(backend).replace("http:", "ws:"),
            client = client(auth),
            auth = auth
        )
        ws.connect()
        assertTrue(opened.await(5, TimeUnit.SECONDS))
        val request = backend.takeRequest()
        assertEquals("Bearer old", request.getHeader("Authorization"))
        assertFalse(request.path!!.contains("old"))
        ws.disconnect()
    }

    @Test
    fun webSocket_reconnectsAfterServerFailureAndClearsNotice() {
        val opened = CountDownLatch(1)
        backend.enqueue(MockResponse().setResponseCode(503))
        backend.enqueue(MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
            override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) = opened.countDown()

            // 서버도 닫아야 tearDown이 연결이 끝나기를 기다리다 실패하지 않는다.
            override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
        }))
        val auth = registered()
        val failed = CountDownLatch(1)
        val ws = RealtimeTranscribeWsClient(
            tag = "test",
            onError = { failed.countDown() },
            baseUrl = url(backend).replace("http:", "ws:"),
            client = client(auth),
            auth = auth
        )
        ws.connect()
        assertTrue(failed.await(5, TimeUnit.SECONDS))
        assertEquals(AiNotice.CAPTION_UNAVAILABLE, auth.notice.value)
        assertTrue(opened.await(5, TimeUnit.SECONDS))
        val deadline = System.currentTimeMillis() + 3_000
        while (auth.notice.value != null && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertNull(auth.notice.value)
        ws.disconnect()
    }

    @Test
    fun webSocket_doesNotReconnectAfterDisconnect() {
        backend.enqueue(MockResponse().setResponseCode(503))
        val auth = registered()
        connectWebSocket(auth)
        Thread.sleep(1_500)
        assertEquals(1, backend.requestCount)
    }

    @Test
    fun webSocket403WithInvalidToken_asksForCodeWithoutReconnect() {
        dispatch({ MockResponse().setResponseCode(403) }, { MockResponse().setResponseCode(401) })
        val auth = registered()
        connectWebSocket(auth)
        assertEquals(2, backend.requestCount)
        assertEquals(AiNotice.CODE_REJECTED, auth.notice.value)
    }

    @Test
    fun webSocket403WithValidToken_reconnectsOnlyOnce() {
        dispatch({ MockResponse().setResponseCode(403) }, { tokenResponse() })
        val auth = registered()
        connectWebSocket(auth)
        assertEquals(3, backend.requestCount)
        assertEquals(AuthState.REGISTERED, auth.state.value)
        assertEquals(AiNotice.CAPTION_UNAVAILABLE, auth.notice.value)
    }

    @Test
    fun webSocket401And429_doNotReconnect() {
        dispatch({ MockResponse().setResponseCode(429) }, { tokenResponse() })
        val limited = registered()
        connectWebSocket(limited)
        assertEquals(1, backend.requestCount)
        assertEquals(AiNotice.CAPTION_RATE_LIMITED, limited.notice.value)

        dispatch({ MockResponse().setResponseCode(401) }, { tokenResponse() })
        val rejected = registered()
        connectWebSocket(rejected)
        assertEquals(2, backend.requestCount)
        assertEquals(AiNotice.CODE_REJECTED, rejected.notice.value)
    }

    @Test
    fun webSocketUnregistered_doesNotConnect() {
        val auth = repository(MemoryStore())
        connectWebSocket(auth)
        assertEquals(0, backend.requestCount)
        assertEquals(AiNotice.CODE_REQUIRED, auth.notice.value)
    }

    private companion object {
        val LIFETIME_MS = TimeUnit.DAYS.toMillis(90)
    }
}
