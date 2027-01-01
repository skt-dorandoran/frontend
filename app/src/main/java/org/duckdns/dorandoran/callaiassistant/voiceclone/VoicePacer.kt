package org.duckdns.dorandoran.callaiassistant.voiceclone

/**
 * 이 휴대폰이 소리를 만드는 속도를 재고, 끊기지 않게 들려주려면 얼마나 모아 둔 뒤 시작해야 하는지 계산한다.
 * 소리의 길이는 모두 프레임 수로 센다. 한 프레임은 약 11.6ms다.
 */
internal class VoicePacer {
    // 한 프레임을 처리하는 데 걸린 시간(ms). 아직 재지 않았으면 실시간의 절반 속도로 본다.
    private var decodeCost = FRAME_MS
    private var convertCost = FRAME_MS
    private var measured = false

    fun record(decodeFrames: Int, decodeMs: Long, convertFrames: Int, convertMs: Long) {
        val weight = if (measured) 0.5 else 1.0
        if (decodeFrames > 0) decodeCost += weight * (decodeMs.toDouble() / decodeFrames - decodeCost)
        if (convertFrames > 0) convertCost += weight * (convertMs.toDouble() / convertFrames - convertCost)
        measured = true
    }

    /** 가장 빨리 들려줄 수 있는 조각 나누기. 잘게 나누면 첫 소리가 빠르지만 겹쳐 계산하는 양이 늘어난다. */
    fun plan(frames: Int): List<Piece> =
        SIZES.map { (first, next) -> split(frames, first, next) }.minBy { startDelayMs(it) }

    /** [rest]를 만드는 동안 끊기지 않으려면 앞으로 재생할 소리가 몇 ms 남아 있어야 하는지. */
    fun startDelayMs(rest: List<Piece>): Long {
        var finished = 0.0
        var played = 0.0
        var delay = 0.0
        for (piece in rest) {
            finished += (piece.decodeFrames * decodeCost + piece.convertFrames * convertCost) * MARGIN
            delay = maxOf(delay, finished - played)
            played += (piece.end - piece.start) * FRAME_MS
        }
        return delay.toLong()
    }

    /** 들려줄 구간 [start, end)와, 그 구간을 만들려고 새로 계산하는 범위. 앞뒤를 겹쳐 이음매를 없앤다. */
    class Piece(val start: Int, val end: Int, have: Int, frames: Int) {
        val convertFrom = maxOf(0, start - CONVERT_CONTEXT)
        val convertTo = minOf(frames, end + CONVERT_CONTEXT)

        /** 기본 음성은 앞 조각에서 [have]까지 만들어 두었다. */
        val have = have
        val decodeFrom = maxOf(0, have - DECODE_CONTEXT)
        val decodeTo = minOf(frames, convertTo + DECODE_CONTEXT)
        val decodeFrames get() = if (convertTo > have) decodeTo - decodeFrom else 0
        val convertFrames get() = convertTo - convertFrom
    }

    companion object {
        const val FRAME_MS = 256 * 1000.0 / 22050
        private const val CONVERT_CONTEXT = 26
        private const val DECODE_CONTEXT = 14

        // 통화 중에는 다른 일도 하므로 잰 값보다 조금 느리게 본다.
        private const val MARGIN = 1.15

        // 첫 조각과 그다음 조각의 크기. 가장 큰 것은 메모리 사용량 때문에 3초로 둔다.
        private val SIZES = listOf(43 to 86, 86 to 86, 86 to 172, 172 to 172, 258 to 258)

        fun split(frames: Int, first: Int, next: Int): List<Piece> {
            val pieces = ArrayList<Piece>()
            var start = 0
            var have = 0
            while (start < frames) {
                val size = if (start == 0) first else next
                // 마지막 조각이 아주 짧게 남지 않게 한다.
                val end = if (frames - start < size * 3 / 2) frames else start + size
                pieces += Piece(start, end, have, frames).also { have = maxOf(have, it.convertTo) }
                start = end
            }
            return pieces
        }
    }
}
