package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.webrtc.SilenceInterventionGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceInterventionGateTest {
    private var now = 100_000L
    private val gate = SilenceInterventionGate { now }

    private fun play() {
        gate.onPlaybackStarted()
        now += 1_000
        gate.onPlaybackFinished()
    }

    @Test
    fun `음성 통화는 양쪽 침묵이 4점5초 안에 모여야 재생한다`() {
        assertNull(gate.onLocalSilence(3.0))
        now += 4_500
        assertEquals(3.4, gate.onRemoteSilence(3.4, textCall = false)!!, 0.0)

        play()
        now += 10_000
        assertNull(gate.onLocalSilence(3.0))
        now += 4_501
        assertNull(gate.onRemoteSilence(3.0, textCall = false))
    }

    @Test
    fun `글만 쓰는 동안 상대방이 조용해질 때마다 재생한다`() {
        // 내 쪽 침묵은 연결 직후 한 번만 온다.
        gate.onLocalSilence(3.0)
        repeat(3) {
            now += 20_000
            assertEquals(3.0, gate.onRemoteSilence(3.0, textCall = true)!!, 0.0)
            play()
        }
    }

    @Test
    fun `같은 상황에서 음성 통화 조건은 재생하지 않는다`() {
        gate.onLocalSilence(3.0)
        repeat(3) {
            now += 20_000
            assertNull(gate.onRemoteSilence(3.0, textCall = false))
        }
    }

    @Test
    fun `재생 중이거나 끝난 뒤 3점2초 안에는 다시 재생하지 않는다`() {
        assertTrue(gate.onRemoteSilence(3.0, textCall = true) != null)
        gate.onPlaybackStarted()
        now += 60_000
        assertNull(gate.onRemoteSilence(3.0, textCall = true))
        gate.onPlaybackFinished()
        now += 3_199
        assertNull(gate.onRemoteSilence(3.0, textCall = true))
        now += 1
        assertTrue(gate.onRemoteSilence(3.0, textCall = true) != null)
    }

    @Test
    fun `알림이 겹쳐도 2점5초에 한 번만 재생한다`() {
        assertTrue(gate.onRemoteSilence(3.0, textCall = true) != null)
        now += 2_499
        assertNull(gate.onRemoteSilence(3.0, textCall = true))
        now += 1
        assertTrue(gate.onRemoteSilence(3.0, textCall = true) != null)
    }

    @Test
    fun `이해 어려움 안내는 상대방이 말하는 중이면 재생하지 않는다`() {
        assertFalse(gate.onComprehensionAlert(remoteSpeaking = true))
        assertTrue(gate.onComprehensionAlert(remoteSpeaking = false))
    }
}
