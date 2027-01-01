package org.duckdns.dorandoran.callaiassistant.stt

/**
 * 인식을 기다리는 음성. 통화 오디오 스레드는 넣기만 하고 기다리지 않는다.
 * [limit]을 넘으면 오래된 음성을 버리고 다시 시작한다. 버린 것은 화면에 알린다.
 */
internal class AudioBacklog(private val limit: Int) {
    private val chunks = ArrayDeque<FloatArray>()
    private var dropped = 0

    @get:Synchronized
    var size = 0
        private set

    @Synchronized
    fun add(pcm: FloatArray) {
        if (size + pcm.size > limit) {
            dropped += size
            chunks.clear()
            size = 0
        }
        chunks.addLast(pcm)
        size += pcm.size
    }

    /** 앞에서부터 [max]개까지 꺼낸다. 조각은 나누지 않는다. */
    @Synchronized
    fun take(max: Int): FloatArray {
        var count = 0
        var samples = 0
        for (chunk in chunks) {
            if (count > 0 && samples + chunk.size > max) break
            samples += chunk.size
            count++
        }
        val out = FloatArray(samples)
        var at = 0
        repeat(count) {
            val chunk = chunks.removeFirst()
            chunk.copyInto(out, at)
            at += chunk.size
        }
        size -= samples
        return out
    }

    /** 마지막으로 부른 뒤 버린 표본 수. */
    @Synchronized
    fun consumeDropped(): Int = dropped.also { dropped = 0 }
}
