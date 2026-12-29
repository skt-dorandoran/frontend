package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.webrtc.CallSignalingManager.IncomingCallInfo
import org.duckdns.dorandoran.callaiassistant.webrtc.IncomingCallTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IncomingCallTrackerTest {
    private val tracker = IncomingCallTracker()
    private val first = IncomingCallInfo("call-1", "room", "01000000000")
    private val second = IncomingCallInfo("call-2", "room", "01011111111")

    @Test
    fun `받기 전에는 계속 울리는 상태로 남는다`() {
        assertTrue(tracker.onIncoming(first))
        assertTrue(tracker.restore(first))
        assertEquals(first, tracker.ringing.value)
    }

    @Test
    fun `받으면 울림이 끝나고 다시 만들어진 화면이 되살리지 못한다`() {
        tracker.onIncoming(first)
        assertTrue(tracker.accept("call-1"))
        assertNull(tracker.ringing.value)
        assertFalse(tracker.restore(first))
        assertFalse(tracker.accept("call-1"))
    }

    @Test
    fun `발신자가 먼저 끊은 전화는 늦게 누른 알림으로 받을 수 없다`() {
        tracker.onIncoming(first)
        assertTrue(tracker.onRemoteEnded("call-1"))
        assertNull(tracker.ringing.value)
        assertFalse(tracker.restore(first))
        assertFalse(tracker.accept("call-1"))
        assertFalse(tracker.onIncoming(first))
    }

    @Test
    fun `통화 중에는 다른 전화가 울리지 않고 끝나면 다시 울린다`() {
        tracker.onIncoming(first)
        tracker.accept("call-1")
        assertFalse(tracker.onIncoming(second))
        tracker.clear()
        assertTrue(tracker.onIncoming(second))
        assertFalse(tracker.isEnded("call-2"))
    }

    @Test
    fun `거절한 전화는 다시 울리지 않는다`() {
        tracker.onIncoming(first)
        tracker.clear()
        assertFalse(tracker.restore(first))
        assertFalse(tracker.onIncoming(first))
    }

    @Test
    fun `다른 전화의 종료 신호는 울리는 전화에 영향을 주지 않는다`() {
        tracker.onIncoming(first)
        assertFalse(tracker.onRemoteEnded("call-2"))
        assertEquals(first, tracker.ringing.value)
    }

    @Test
    fun `연결이 잠깐 끊겨도 알림에서 받을 수 있다`() {
        tracker.onIncoming(first)
        tracker.onConnectionLost()
        assertNull(tracker.ringing.value)
        assertTrue(tracker.accept("call-1"))
    }

    @Test
    fun `받은 직후 상대방이 끊어도 다음 전화를 받을 수 있다`() {
        tracker.onIncoming(first)
        tracker.accept(first.callId)
        tracker.onRemoteEnded(first.callId)
        assertTrue(tracker.onIncoming(second))
    }

    @Test
    fun `이미 받은 전화는 받기 실패 정리에 영향을 받지 않는다`() {
        tracker.onIncoming(first)
        tracker.accept(first.callId)
        tracker.dismiss(first.callId)
        assertFalse(tracker.isEnded(first.callId))
        assertFalse(tracker.onIncoming(second))
    }
}
