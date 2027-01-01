package org.duckdns.dorandoran.callaiassistant.voiceclone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePacerTest {
    /** 실시간의 [speed]배가 걸리는 기기. 1보다 크면 만드는 속도가 재생보다 느리다. */
    private fun pacer(speed: Double) = VoicePacer().apply {
        val ms = (1000 * VoicePacer.FRAME_MS * speed / 2).toLong()
        record(1000, ms, 1000, ms)
    }

    private fun costMs(piece: VoicePacer.Piece, speed: Double) =
        (piece.decodeFrames + piece.convertFrames) * VoicePacer.FRAME_MS * speed / 2

    @Test
    fun pieces_coverEveryFrameOnce() {
        for (frames in listOf(1, 42, 43, 64, 65, 200, 517, 1200)) {
            for (speed in listOf(0.2, 0.9, 3.0)) {
                val pieces = pacer(speed).plan(frames)
                assertEquals(0, pieces.first().start)
                assertEquals(frames, pieces.last().end)
                assertTrue(pieces.zipWithNext().all { (a, b) -> a.end == b.start })
                // 기본 음성도 빠지거나 겹치지 않게 이어 붙인다.
                var have = 0
                for (piece in pieces) {
                    assertEquals(have, piece.have)
                    assertTrue(piece.decodeFrom <= have && piece.decodeTo >= piece.convertTo)
                    have = maxOf(have, piece.convertTo)
                }
                assertEquals(frames, have)
            }
        }
    }

    @Test
    fun waitingForStartDelay_neverRunsOut() {
        for (frames in listOf(60, 260, 517, 1000)) {
            for (speed in listOf(0.3, 0.8, 1.0, 1.5, 3.2)) {
                val pacer = pacer(speed)
                val pieces = pacer.plan(frames)
                val start = pacer.startDelayMs(pieces)
                var finished = 0.0
                for (piece in pieces) {
                    finished += costMs(piece, speed)
                    assertTrue("$frames $speed", finished <= start + 1 + piece.start * VoicePacer.FRAME_MS)
                }
            }
        }
    }

    @Test
    fun fastPhoneStartsBeforeSentenceIsFinished() {
        val fast = pacer(0.3)
        assertTrue(fast.startDelayMs(fast.plan(517)) < 800)
        // 느린 기기는 잘게 나누지 않아 다시 계산하는 양을 줄인다.
        assertTrue(pacer(3.0).plan(517).size < fast.plan(517).size)
    }

    @Test
    fun slowerMeasurementMakesItWaitLonger() {
        val pacer = pacer(0.5)
        val before = pacer.startDelayMs(pacer.plan(517))
        val ms = (100 * VoicePacer.FRAME_MS * 2).toLong()
        repeat(3) { pacer.record(100, ms, 100, ms) }
        assertTrue(pacer.startDelayMs(pacer.plan(517)) > before * 2)
    }
}
