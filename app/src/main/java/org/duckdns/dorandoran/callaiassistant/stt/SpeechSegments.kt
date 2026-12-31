package org.duckdns.dorandoran.callaiassistant.stt

import kotlin.math.sqrt

/** 녹음에서 말이 있는 부분을 찾고, 모델이 한 번에 받을 수 있는 길이로 나눈다. */
object SpeechSegments {
    private const val FRAME_MS = 20
    private const val MARGIN_FRAMES = 300 / FRAME_MS
    private const val QUIET_FRAMES = 200 / FRAME_MS
    // 가장 큰 소리의 3%보다 작으면 말로 보지 않는다. 녹음 전체가 이 크기보다 작으면 무음이다.
    private const val SPEECH_RATIO = 0.03
    private const val SILENCE_RMS = 60.0

    /** 앞뒤 무음을 뺀 구간들. 말이 없으면 빈 목록. [maxSeconds]보다 길면 뒤쪽 3분의 1에서 가장 조용한 곳을 자른다. */
    fun split(recording: SpeechRecording, maxSeconds: Int): List<IntRange> {
        val frame = recording.sampleRate * FRAME_MS / 1000
        if (frame == 0) return emptyList()
        val rms = DoubleArray(recording.samples.size / frame) { i ->
            var energy = 0.0
            for (at in i * frame until (i + 1) * frame) energy += recording.samples[at].toDouble() * recording.samples[at]
            sqrt(energy / frame)
        }
        val loudest = rms.maxOrNull() ?: return emptyList()
        if (loudest < SILENCE_RMS) return emptyList()
        val threshold = loudest * SPEECH_RATIO
        val first = (rms.indexOfFirst { it >= threshold } - MARGIN_FRAMES).coerceAtLeast(0)
        val end = (rms.indexOfLast { it >= threshold } + 1 + MARGIN_FRAMES).coerceAtMost(rms.size)

        val maxFrames = maxSeconds * 1000 / FRAME_MS
        val result = ArrayList<IntRange>()
        var start = first
        while (end - start > maxFrames) {
            val cut = quietest(rms, start + maxFrames * 2 / 3, start + maxFrames)
            result.add(start * frame until cut * frame)
            start = cut
        }
        result.add(start * frame until end * frame)
        return result
    }

    private fun quietest(rms: DoubleArray, from: Int, to: Int): Int {
        var best = to
        var bestSum = Double.MAX_VALUE
        for (at in from..to - QUIET_FRAMES) {
            var sum = 0.0
            for (i in at until at + QUIET_FRAMES) sum += rms[i]
            if (sum < bestSum) {
                bestSum = sum
                best = at + QUIET_FRAMES / 2
            }
        }
        return best
    }
}
