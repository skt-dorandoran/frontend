package org.duckdns.dorandoran.callaiassistant.voiceclone

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** 목소리 녹음을 모델 입력으로 바꾸고, 합성한 소리를 WAV로 쓴다. */
internal object VoiceAudio {
    private const val TIMEOUT_US = 10_000L
    private const val TAPS = 16

    /** 녹음 파일을 모노로 풀어 [sampleRate]로 바꾼다. */
    fun decode(file: File, sampleRate: Int): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IOException("no audio track")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val chunks = ArrayList<FloatArray>()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            while (true) {
                if (!inputDone) {
                    val index = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        val size = extractor.readSampleData(decoder.getInputBuffer(index)!!, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val index = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = decoder.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    val encoding = decoder.outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    if (encoding != AudioFormat.ENCODING_PCM_16BIT) throw IOException("unsupported pcm encoding")
                } else if (index >= 0) {
                    if (info.size > 0) {
                        val pcm = decoder.getOutputBuffer(index)!!.apply { position(info.offset).limit(info.offset + info.size) }
                            .order(ByteOrder.nativeOrder()).asShortBuffer()
                        chunks += FloatArray(pcm.remaining() / channels) {
                            var sum = 0f
                            repeat(channels) { sum += pcm.get() }
                            sum / channels / 32768f
                        }
                    }
                    decoder.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
            return resample(concat(chunks), rate, sampleRate)
        } finally {
            codec?.release()
            extractor.release()
        }
    }

    /** 창을 씌운 sinc로 샘플레이트를 바꾼다. 내릴 때는 새 대역 밖의 소리를 먼저 막는다. */
    fun resample(input: FloatArray, from: Int, to: Int): FloatArray {
        if (from == to || input.isEmpty()) return input
        val step = from.toDouble() / to
        val cutoff = min(1.0, to.toDouble() / from) * 0.95
        val half = ceil(TAPS / cutoff).toInt()
        // 위치의 소수부는 from/to를 약분한 분모만큼만 반복된다.
        val phases = to / gcd(from, to)
        val kernels = Array(phases) { phase ->
            val shift = (phase * step) % 1.0
            val kernel = DoubleArray(2 * half) { k ->
                val x = k - half + 1 - shift
                val window = if (kotlin.math.abs(x) >= half) 0.0 else 0.5 + 0.5 * cos(PI * x / half)
                val y = PI * x * cutoff
                (if (kotlin.math.abs(y) < 1e-9) 1.0 else sin(y) / y) * window
            }
            val sum = kernel.sum()
            FloatArray(kernel.size) { (kernel[it] / sum).toFloat() }
        }
        return FloatArray((input.size.toLong() * to / from).toInt()) { i ->
            val base = (i.toLong() * from / to).toInt()
            val kernel = kernels[i % phases]
            var sum = 0f
            for (k in kernel.indices) {
                val at = base + k - half + 1
                if (at in input.indices) sum += input[at] * kernel[k]
            }
            sum
        }
    }

    /** 앞뒤의 조용한 부분을 뺀다. 말소리가 없으면 빈 배열. */
    fun trim(audio: FloatArray, sampleRate: Int): FloatArray {
        val frame = sampleRate / 50
        val level = FloatArray(audio.size / frame) { f ->
            var sum = 0f
            for (i in f * frame until (f + 1) * frame) sum += audio[i] * audio[i]
            sqrt(sum / frame)
        }
        if (level.isEmpty()) return FloatArray(0)
        val threshold = max(level.sorted()[level.size * 95 / 100] * 0.1f, 1e-3f)
        val first = level.indexOfFirst { it > threshold }
        if (first < 0) return FloatArray(0)
        val last = level.indexOfLast { it > threshold }
        return audio.copyOfRange(max(0, first - 5) * frame, min(audio.size, (last + 6) * frame))
    }

    fun concat(chunks: List<FloatArray>): FloatArray {
        val out = FloatArray(chunks.sumOf { it.size })
        var at = 0
        chunks.forEach {
            it.copyInto(out, at)
            at += it.size
        }
        return out
    }

    fun writeWav(file: File, audio: FloatArray, sampleRate: Int) {
        val size = audio.size * 2
        val buffer = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(size)
        audio.forEach { buffer.putShort((it.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        file.writeBytes(buffer.array())
    }

    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}
