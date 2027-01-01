package org.duckdns.dorandoran.callaiassistant.auth

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
import java.util.concurrent.Executors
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
        AuthRepository(store, AuthApi(plain, url(backend)) { nowMs }, { nowMs }, { nowMs })

    /** [ageRatio]만큼 유효 기간이 지난 토큰이 저장된 상태 */
    private fun registered(ageRatio: Double = 0.0): AuthRepository {
        nowMs = (LIFETIME_MS * ageRatio).toLong()
        return repository(MemoryStore(AuthToken("old", 0, LIFETIME_MS)))
    }

    private fun client(auth: AuthRepository, onRequestToken: () -> Unit = {}): OkHttpClient =
        plain.newBuilder()
            .addInterceptor(AuthInterceptor(auth, listOf(url(backend), url(backend).replace("http:", "ws:")), onRequestToken))
            .build()

    private fun tokenResponse(value: String = "new") = MockResponse()
        .setBody("""{"accessToken":"$value","tokenType":"Bearer","expiresIn":${LIFETIME_MS / 1000}}""")

    private fun get(client: OkHttpClient, url: String): Int =
        client.newCall(Request.Builder().url(url).build()).execute().use { it.code }

    @Test
    fun register_sendsEmptyBodyWithoutTokenAndStoresToken() {
        backend.enqueue(tokenResponse())
        val store = MemoryStore()
        val auth = repository(store)
        assertFalse(auth.registered.value)
        assertNull(auth.notice.value)

        assertEquals("new", auth.ensureToken()?.value)

        val request = backend.takeRequest()
        assertEquals("/api/v1/auth/register", request.path)
        assertNull(request.getHeader("Authorization"))
        assertEquals("{}", request.body.readUtf8())
        assertEquals("new", store.saved?.value)
        assertEquals(LIFETIME_MS, store.saved?.expiresAtMs)
        assertTrue(auth.registered.value)
    }

    @Test
    fun savedToken_isUsedWithoutRegistering() {
        val auth = registered()
        assertTrue(auth.registered.value)
        assertEquals("old", auth.ensureToken()?.value)
        assertEquals(0, backend.requestCount)
    }

    @Test
    fun concurrentRegister_sendsOneRequest() {
        for (response in listOf(tokenResponse(), MockResponse().setResponseCode(500))) {
            val auth = repository(MemoryStore())
            val before = backend.requestCount
            backend.enqueue(response.setHeadersDelay(200, TimeUnit.MILLISECONDS))
            val start = CountDownLatch(1)
            val threads = List(8) { thread { start.await(); auth.ensureToken() } }
            start.countDown()
            threads.forEach { it.join(5000) }
            assertEquals(before + 1, backend.requestCount)
        }
    }

    @Test
    fun failedRegister_waitsLongerEachTimeAndStops() {
        val auth = repository(MemoryStore())
        val delays = mutableListOf<Long>()
        while (true) {
            backend.enqueue(MockResponse().setResponseCode(500))
            assertNull(auth.ensureToken())
            val delay = auth.registerDelayMs() ?: break
            delays += delay
            nowMs += delay - 1
            assertNull(auth.ensureToken())
            assertEquals(delays.size, backend.requestCount)
            nowMs += 1
        }
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L), delays.take(4))
        assertEquals(TimeUnit.MINUTES.toMillis(30), delays.last())
        assertEquals(12, backend.requestCount)

        nowMs += TimeUnit.DAYS.toMillis(1)
        assertNull(auth.ensureToken())
        assertEquals(12, backend.requestCount)

        // 네트워크에 다시 연결되면 이어서 등록한다.
        auth.allowRegister()
        backend.enqueue(tokenResponse())
        repeat(12) { backend.takeRequest() }
        assertNotNull(auth.ensureToken())
    }

    @Test
    fun failedRegister_followsRetryAfterEvenIfNetworkChanges() {
        val auth = repository(MemoryStore())
        backend.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After", "90"))
        assertNull(auth.ensureToken())
        auth.allowRegister()
        assertEquals(90_000L, auth.registerDelayMs())
    }

    @Test
    fun register_survivesBadResponseAndConnectionFailure() {
        backend.enqueue(MockResponse().setBody("not json"))
        assertNull(repository(MemoryStore()).ensureToken())
        val auth = repository(MemoryStore())
        backend.shutdown()
        assertNull(auth.ensureToken())
        assertFalse(auth.registered.value)
    }

    @Test
    fun keeper_retriesByItselfAndRightAfterNetworkReturns() {
        val executor = Executors.newSingleThreadScheduledExecutor()
        try {
            val api = AuthApi(plain, url(backend))
            val clock = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) }
            val auth = AuthRepository(MemoryStore(), api, elapsed = clock)
            backend.enqueue(MockResponse().setResponseCode(500))
            backend.enqueue(tokenResponse())
            TokenKeeper(auth, executor).check()
            assertNotNull(backend.takeRequest(5, TimeUnit.SECONDS))
            assertNull(backend.takeRequest(3, TimeUnit.SECONDS))
            assertNotNull(backend.takeRequest(5, TimeUnit.SECONDS))

            // 오래 기다려야 하는 상태에서도 다시 연결되면 바로 등록한다.
            nowMs = 0
            val waiting = repository(MemoryStore())
            repeat(5) {
                backend.enqueue(MockResponse().setResponseCode(500))
                waiting.ensureToken()
                backend.takeRequest()
                if (it < 4) nowMs += waiting.registerDelayMs()!!
            }
            nowMs += 6_000
            assertEquals(74_000L, waiting.registerDelayMs())
            backend.enqueue(tokenResponse())
            TokenKeeper(waiting, executor).retryNow()
            assertNotNull(backend.takeRequest(3, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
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
    fun unregistered_registersThenSendsRequest() {
        val client = client(repository(MemoryStore()))
        backend.enqueue(tokenResponse())
        backend.enqueue(MockResponse())
        assertEquals(200, get(client, url(backend) + "/api/v1/x"))
        assertEquals("/api/v1/auth/register", backend.takeRequest().path)
        assertEquals("Bearer new", backend.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun registerFailure_doesNotSendRequestAndTellsOnlyAiTextIsUnavailable() {
        var requested = 0
        val auth = repository(MemoryStore())
        val client = client(auth) { requested++ }
        backend.enqueue(MockResponse().setResponseCode(500))
        assertThrows(AuthRequiredException::class.java) { get(client, url(backend) + "/api/v1/x") }
        assertNull(auth.notice.value)
        assertThrows(AuthRequiredException::class.java) { get(client, url(backend) + "/api/v1/ai/correct-speech") }
        assertEquals(AiNotice.AI_UNAVAILABLE, auth.notice.value)
        assertEquals(1, backend.requestCount)
        assertEquals(2, requested)
    }

    @Test
    fun rejectedToken_isReplacedAndRequestIsSentAgain() {
        val store = MemoryStore(AuthToken("old", 0, LIFETIME_MS))
        val auth = repository(store)
        backend.enqueue(MockResponse().setResponseCode(401).setHeader("WWW-Authenticate", "Bearer"))
        backend.enqueue(tokenResponse())
        backend.enqueue(MockResponse())

        assertEquals(200, get(client(auth), url(backend) + "/api/v1/x"))

        assertEquals(listOf("Bearer old", null, "Bearer new"), List(3) { backend.takeRequest().getHeader("Authorization") })
        assertEquals("new", store.saved?.value)
        assertEquals(0L, auth.registerDelayMs())
    }

    @Test
    fun newTokenRejectedAgain_doesNotRegisterInLoop() {
        val auth = registered()
        val client = client(auth)
        val unauthorized = MockResponse().setResponseCode(401)
        listOf(unauthorized, tokenResponse(), unauthorized).forEach(backend::enqueue)
        assertEquals(401, get(client, url(backend) + "/api/v1/x"))
        assertFalse(auth.registered.value)

        assertThrows(AuthRequiredException::class.java) { get(client, url(backend) + "/api/v1/x") }
        assertEquals(3, backend.requestCount)

        nowMs += 5_000
        listOf(tokenResponse(), unauthorized).forEach(backend::enqueue)
        assertEquals(401, get(client, url(backend) + "/api/v1/x"))
        assertEquals(10_000L, auth.registerDelayMs())
    }

    @Test
    fun late401ForOldToken_keepsNewToken() {
        val auth = registered()
        val old = auth.currentToken()!!
        auth.onTokenRejected(old)
        backend.enqueue(tokenResponse())
        auth.ensureToken()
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
        assertFalse(auth.registered.value)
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

    @Test
    fun captionNotice_isClearedWhenCaptionsRecover() {
        val auth = registered()
        for (notice in listOf(AiNotice.CAPTION_UNAVAILABLE, AiNotice.CAPTION_SKIPPED)) {
            auth.report(notice)
            auth.onCaptionsRecovered()
            assertNull(auth.notice.value)
        }

        // 다른 안내는 자막이 돌아와도 그대로 둔다.
        auth.report(AiNotice.AI_UNAVAILABLE)
        auth.onCaptionsRecovered()
        assertEquals(AiNotice.AI_UNAVAILABLE, auth.notice.value)
    }

    private companion object {
        val LIFETIME_MS = TimeUnit.DAYS.toMillis(90)
    }
}
