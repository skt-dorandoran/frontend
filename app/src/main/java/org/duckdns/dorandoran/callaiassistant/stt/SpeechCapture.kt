package org.duckdns.dorandoran.callaiassistant.stt

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 16비트 모노 음성. */
class SpeechRecording(val samples: ShortArray, val sampleRate: Int) {
    val durationMs: Long get() = samples.size * 1000L / sampleRate

    /** 서버에 보낼 WAV. 파일로 남기지 않으려고 메모리에서 만든다. */
    fun toWav(): ByteArray {
        val dataSize = samples.size * 2
        val out = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
        out.putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
        out.put("data".toByteArray()).putInt(dataSize)
        out.asShortBuffer().put(samples)
        return out.array()
    }
}

/**
 * AI 보정에서 말하는 동안의 마이크 원음을 메모리에만 모은다.
 * [append]는 녹음 스레드에서, 나머지는 화면에서 부른다.
 */
class SpeechCapture(private val maxSeconds: Int = MAX_SECONDS) {
    private val blocks = ArrayList<ShortArray>()
    private var used = 0
    private var sampleRate = 0
    private var recording = false
    private var broken = false

    @Synchronized
    fun start() {
        clear()
        recording = true
    }

    @Synchronized
    fun append(pcm16: ByteArray, rate: Int, channels: Int) {
        if (!recording || broken || rate <= 0 || channels <= 0) return
        if (sampleRate == 0) sampleRate = rate
        val input = ByteBuffer.wrap(pcm16).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val frames = input.remaining() / channels
        // 일부만 받아쓰면 말의 뒷부분이 사라지므로, 길이를 넘기거나 형식이 바뀌면 전체를 쓰지 않는다.
        if (rate != sampleRate || total() + frames > maxSeconds.toLong() * sampleRate) {
            clear()
            recording = true
            broken = true
            return
        }
        for (frame in 0 until frames) {
            var sum = 0
            for (channel in 0 until channels) sum += input.get(frame * channels + channel)
            if (blocks.isEmpty() || used == blocks.last().size) {
                blocks.add(ShortArray(sampleRate))
                used = 0
            }
            blocks.last()[used++] = (sum / channels).toShort()
        }
    }

    /** 녹음을 끝내고 넘겨준다. 소리가 없거나 전체를 담지 못했으면 null. */
    @Synchronized
    fun finish(): SpeechRecording? {
        val size = total().toInt()
        val result = if (!recording || size == 0) {
            null
        } else {
            val samples = ShortArray(size)
            var at = 0
            for (block in blocks) {
                val count = minOf(block.size, size - at)
                block.copyInto(samples, at, 0, count)
                at += count
            }
            SpeechRecording(samples, sampleRate)
        }
        clear()
        return result
    }

    @Synchronized
    fun cancel() = clear()

    private fun total(): Long = if (blocks.isEmpty()) 0 else (blocks.size - 1L) * sampleRate + used

    private fun clear() {
        blocks.forEach { it.fill(0) }
        blocks.clear()
        used = 0
        sampleRate = 0
        recording = false
        broken = false
    }

    companion object {
        const val MAX_SECONDS = 60
    }
}
