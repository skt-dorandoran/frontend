package org.duckdns.dorandoran.callaiassistant

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.duckdns.dorandoran.callaiassistant.webrtc.IceServerConfig
import org.duckdns.dorandoran.callaiassistant.webrtc.IceServerRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class IceServerRepositoryTest {
    private val server = MockWebServer()
    private val fallback = listOf(IceServerConfig("stun:fallback:3478"))
    private var nowMs = 0L
    private val repository by lazy {
        IceServerRepository(OkHttpClient(), server.url("/").toString().trimEnd('/'), fallback) { nowMs }
    }

    @After
    fun tearDown() = server.shutdown()

    private fun issue(user: String) = MockResponse().setBody(
        """{"iceServers":[{"urls":["stun:t:3478"]},
           {"urls":["turn:t:3478?transport=udp","turn:t:3478?transport=tcp"],"username":"$user","credential":"pw"}],
           "expiresIn":3600}"""
    )

    private fun servers(user: String) = listOf(
        IceServerConfig("stun:t:3478"),
        IceServerConfig("turn:t:3478?transport=udp", user, "pw"),
        IceServerConfig("turn:t:3478?transport=tcp", user, "pw")
    )

    @Test
    fun usesIssuedServersAndRefreshesAfterHalfLifetime() {
        assertEquals(fallback, repository.current())
        server.enqueue(issue("a"))
        server.enqueue(issue("b"))

        repository.refreshIfNeeded()
        assertEquals("/api/v1/call/ice-servers", server.takeRequest().path)
        assertEquals(servers("a"), repository.current())

        nowMs = 1_799_000
        repository.refreshIfNeeded()
        assertEquals(1, server.requestCount)

        nowMs = 1_800_000
        repository.refreshIfNeeded()
        assertEquals(servers("b"), repository.current())
    }

    @Test
    fun keepsIssuedServersOnFailureUntilTheyExpire() {
        server.enqueue(issue("a"))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody("not json"))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        repository.refreshIfNeeded()

        nowMs = 3_599_000
        repeat(2) { repository.refreshIfNeeded() }
        assertEquals(servers("a"), repository.current())

        nowMs = 3_600_000
        repository.refreshIfNeeded()
        assertEquals(fallback, repository.current())
    }

    @Test
    fun usesFallbackWhenServerHasNoTurn() {
        server.enqueue(MockResponse().setBody("""{"iceServers":[],"expiresIn":3600}"""))
        repository.refreshIfNeeded()
        assertEquals(fallback, repository.current())
    }
}
