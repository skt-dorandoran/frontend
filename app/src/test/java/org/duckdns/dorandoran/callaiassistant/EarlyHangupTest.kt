package org.duckdns.dorandoran.callaiassistant

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.duckdns.dorandoran.callaiassistant.screens.ScreenTestApp
import org.duckdns.dorandoran.callaiassistant.screens.ShadowWebRtcManager
import org.duckdns.dorandoran.callaiassistant.webrtc.CallSignalingManager
import org.duckdns.dorandoran.callaiassistant.webrtc.EndSignals
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcManager
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicReference

/** 발신 연결이 맺어지기 전에 끊은 통화 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [33],
    application = ScreenTestApp::class,
    shadows = [ShadowWebRtcManager::class],
    instrumentedPackages = ["org.duckdns.dorandoran.callaiassistant.webrtc"]
)
class EarlyHangupTest {
    private class FakeSocket : WebSocket {
        val sent = mutableListOf<String>()
        override fun send(text: String) = sent.add(text)
        override fun send(bytes: ByteString) = true
        override fun close(code: Int, reason: String?) = true
        override fun cancel() = Unit
        override fun queueSize() = 0L
        override fun request() = Request.Builder().url("http://localhost/").build()
    }

    private val context = ApplicationProvider.getApplicationContext<ScreenTestApp>()
    private val listening = FakeSocket()
    private val signaling = CallSignalingManager(context).also { manager ->
        val field = CallSignalingManager::class.java.getDeclaredField("webSocketRef").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        (field.get(manager) as AtomicReference<WebSocket?>).set(listening)
    }
    private val manager = WebRtcManager(context, signaling)

    private fun hungUp() = listening.sent.map(::JSONObject).filter { it.getString("type") == "hangup" }.map { it.getString("callId") }

    private fun callSocket() =
        WebRtcManager::class.java.getDeclaredField("webSocket").apply { isAccessible = true }.get(manager)

    @Test
    fun `걸자마자 끊으면 종료 신호를 보내고 발신 연결을 만들지 않는다`() {
        manager.joinAsCaller("first")
        manager.hangup()
        assertEquals(listOf("first"), hungUp())

        // TURN 계정 준비가 끝난 뒤에도 연결하지 않아야 한다.
        repeat(50) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }
        assertNull(callSocket())
        manager.hangup()
        assertEquals(listOf("first"), hungUp())
    }

    @Test
    fun `바로 새로 건 통화는 끊지 않는다`() {
        manager.joinAsCaller("first")
        manager.hangup()
        manager.joinAsCaller("second")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("first"), hungUp())

        manager.hangup()
        assertEquals(listOf("first", "second"), hungUp())
    }

    @Test
    fun `걸지 않았으면 종료 신호를 보내지 않는다`() {
        manager.hangup()
        assertEquals(emptyList<String>(), hungUp())
    }

    @Test
    fun `끊긴 사이 보낸 종료 신호는 다시 연결되면 한 번만 보내고 오래되면 버린다`() {
        var now = 0L
        val signals = EndSignals { now }
        signals.add("old")
        now = 60_000
        signals.add("new")
        now = 120_000
        assertEquals(listOf("new"), signals.take())
        assertEquals(emptyList<String>(), signals.take())
    }
}
