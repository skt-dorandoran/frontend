package org.duckdns.dorandoran.callaiassistant

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.duckdns.dorandoran.callaiassistant.webrtc.CustomAudioDeviceModule
import org.duckdns.dorandoran.callaiassistant.webrtc.TtsMixerState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 만드는 대로 넣은 조각이 통화로 이어져 나가는지 확인한다. */
class TtsStreamTest {
    private val rate = 48000

    @After
    fun tearDown() = CustomAudioDeviceModule.clearTtsQueue()

    private fun piece(value: Float, ms: Int) = FloatArray(rate / 1000 * ms) { value }

    /** 녹음 스레드처럼 꺼내되, 기다리지 않고 들어오는 대로 모은다. */
    private suspend fun receive(count: Int): List<Short> {
        val out = ArrayList<Short>()
        val block = ShortArray(480)
        repeat(1000) {
            val n = TtsMixerState.ring.pop(block, block.size, 1)
            repeat(n) { out += block[it] }
            if (out.size >= count) return out
            if (n == 0) delay(5)
        }
        return out
    }

    @Test
    fun pieces_areSentInOrderWithoutLoss() = runBlocking {
        val stream = CustomAudioDeviceModule.openTtsStream(rate)
        assertTrue(stream.trySend(piece(0.1f, 400)).isSuccess)
        val first = receive(rate / 1000 * 400)
        // 늦게 만들어진 조각도 앞 조각을 지우지 않고 이어진다.
        delay(50)
        assertTrue(stream.trySend(piece(0.2f, 300)).isSuccess)
        assertTrue(stream.trySend(piece(0.3f, 300)).isSuccess)
        stream.close()
        val rest = receive(rate / 1000 * 600)
        assertEquals(rate / 1000 * 400, first.size)
        assertEquals(rate / 1000 * 600, rest.size)
        assertEquals(3, (first + rest).distinct().size)
        assertEquals((first + rest).sorted(), first + rest)
    }

    @Test
    fun clearingOrSpeakingAgain_dropsTheRest() = runBlocking {
        val old = CustomAudioDeviceModule.openTtsStream(rate)
        old.trySend(piece(0.1f, 1000))
        receive(480)
        CustomAudioDeviceModule.injectTtsPcm(piece(0.3f, 200), rate)
        val loud = (0.3f * 1.35f * Short.MAX_VALUE).toInt().toShort()
        val heard = receive(rate * 2).dropWhile { it != loud }
        assertEquals(rate / 1000 * 200, heard.size)
        assertFalse(old.trySend(piece(0.1f, 20)).isSuccess)

        val cleared = CustomAudioDeviceModule.openTtsStream(rate)
        cleared.trySend(piece(0.1f, 1000))
        receive(480)
        CustomAudioDeviceModule.clearTtsQueue()
        delay(100)
        assertEquals(0, TtsMixerState.ring.available)
        assertFalse(cleared.trySend(piece(0.1f, 20)).isSuccess)
    }
}
