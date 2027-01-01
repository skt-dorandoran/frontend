package org.duckdns.dorandoran.callaiassistant

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.duckdns.dorandoran.callaiassistant.webrtc.CONNECT_FAILED_NOTICE
import org.duckdns.dorandoran.callaiassistant.webrtc.CallConnector
import org.duckdns.dorandoran.callaiassistant.webrtc.CallConnector.Step
import org.duckdns.dorandoran.callaiassistant.webrtc.connectFailureNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CallConnectorTest {
    private var now = 0L
    private val steps = mutableListOf<Pair<Long, Step>>()
    private var timeouts = 0
    private val connector = CallConnector(CoroutineScope(Dispatchers.Main), { steps += now to it }, { timeouts++ })

    private fun pass(seconds: Long) = repeat(seconds.toInt()) {
        now++
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    }

    @Test
    fun `offer가 오지 않으면 수락을 다시 보내고 연결을 바꾸다가 20초에 포기한다`() {
        connector.start(isCallee = true)
        pass(19)
        assertEquals(
            listOf(
                2L to Step.ACCEPT, 4L to Step.RECONNECT, 6L to Step.ACCEPT, 8L to Step.ACCEPT, 10L to Step.RECONNECT,
                12L to Step.ACCEPT, 14L to Step.ACCEPT, 16L to Step.RECONNECT, 18L to Step.ACCEPT
            ),
            steps
        )
        assertEquals(0, timeouts)
        pass(1)
        assertEquals(1, timeouts)
        assertFalse(connector.active)
        pass(60)
        assertEquals(9, steps.size)
        assertEquals(1, timeouts)
    }

    @Test
    fun `offer를 받으면 수락을 더 보내지 않고, 그 뒤로 조용하면 연결을 바꾼다`() {
        connector.start(isCallee = true)
        pass(1)
        connector.onSignal(isOffer = true)
        pass(18)
        assertEquals(listOf(10L to Step.RECONNECT, 16L to Step.RECONNECT), steps)
    }

    @Test
    fun `신호가 계속 오면 연결을 바꾸지 않는다`() {
        connector.start(isCallee = true)
        connector.onSignal(isOffer = true)
        repeat(19) {
            pass(1)
            connector.onSignal()
        }
        assertEquals(emptyList<Any>(), steps)
    }

    @Test
    fun `발신자는 조용하면 연결을 바꾸고 신호가 오면 offer를 새로 보낸다`() {
        connector.start(isCallee = false)
        pass(9)
        connector.onSignal()
        pass(10)
        assertEquals(listOf(8L to Step.RECONNECT, 14L to Step.OFFER), steps)
        pass(1)
        assertEquals(1, timeouts)
    }

    @Test
    fun `연결되면 멈추고 다음 통화는 처음부터 센다`() {
        connector.start(isCallee = true)
        pass(3)
        connector.stop()
        pass(60)
        assertEquals(1, steps.size)
        assertEquals(0, timeouts)

        connector.start(isCallee = false)
        pass(15)
        connector.start(isCallee = false) // 겹쳐 시작해도 시간 제한이 늦어지지 않는다.
        pass(5)
        assertEquals(1, timeouts)
    }

    @Test
    fun `연결되지 못하고 끝난 통화에만 안내한다`() {
        fun notice(reason: String?, isCallee: Boolean, answered: Boolean = true, connected: Boolean = false) =
            connectFailureNotice(reason, isCallee, answered, connected)
        for (isCallee in listOf(true, false)) {
            assertEquals(CONNECT_FAILED_NOTICE, notice("connect_timeout", isCallee))
            assertNull(notice("ice_timeout", isCallee, connected = true))
            assertNull(notice("remote_hangup", isCallee, connected = true))
            assertNull(notice(null, isCallee))
        }
        assertEquals(CONNECT_FAILED_NOTICE, notice("remote_hangup", isCallee = false))
        assertEquals("상대방이 전화를 끊었습니다", notice("remote_hangup", isCallee = true))
        assertNull(notice("remote_hangup", isCallee = false, answered = false))
        assertEquals(CONNECT_FAILED_NOTICE, notice("signaling_SocketTimeoutException", isCallee = false, answered = false))
        assertNull(notice("rejected", isCallee = false, answered = false))
    }
}
