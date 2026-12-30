package org.duckdns.dorandoran.callaiassistant.webrtc

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * 고정 크기 TTS PCM 큐. [pop]은 녹음 스레드용으로 잠금과 메모리 할당이 없다.
 * [push]와 [clear]는 녹음 스레드가 아닌 어느 스레드에서나 호출할 수 있다.
 */
class TtsPcmRing {
    private val samples = ShortArray(CAPACITY)
    private val producerLock = Any()

    // 누적 위치. 감소하지 않는다.
    private val writePosition = AtomicLong()
    private val readPosition = AtomicLong()

    /** 큐에 남은 샘플 수. */
    val available: Int
        get() {
            val read = readPosition.get()
            return (writePosition.get() - read).coerceAtMost(CAPACITY.toLong()).toInt()
        }

    /** 들어간 샘플 수를 반환한다. 가득 차면 넘치는 뒷부분을 버린다. */
    fun push(data: ShortArray): Int = synchronized(producerLock) {
        val write = writePosition.get()
        val count = minOf(data.size, CAPACITY - (write - readPosition.get()).toInt())
        val start = (write % CAPACITY).toInt()
        val head = minOf(count, CAPACITY - start)
        data.copyInto(samples, start, 0, head)
        data.copyInto(samples, 0, head, count)
        writePosition.set(write + count)
        count
    }

    /** 최대 [maxCount]개를 [channels]의 배수로 꺼낸다. 꺼내는 도중 [clear]가 호출되면 0. */
    fun pop(out: ShortArray, maxCount: Int, channels: Int): Int {
        val read = readPosition.get()
        var count = minOf(maxCount.toLong(), writePosition.get() - read).toInt()
        count -= count % channels
        if (count <= 0) return 0
        val start = (read % CAPACITY).toInt()
        val head = minOf(count, CAPACITY - start)
        samples.copyInto(out, 0, start, start + head)
        samples.copyInto(out, head, 0, count - head)
        // 그 사이 clear가 위치를 옮겼으면 읽은 데이터는 버린다.
        return if (readPosition.compareAndSet(read, read + count)) count else 0
    }

    fun clear() = synchronized(producerLock) {
        readPosition.set(writePosition.get())
    }

    companion object {
        /** 48kHz 모노 2초. 주입 지연이 길어지지 않도록 제한한다. */
        const val CAPACITY = 48000 * 2
    }
}

/** 프로세스 전체에서 공유하는 TTS 큐와 마이크 음소거. 장치를 다시 시작해도 음소거는 유지된다. */
object TtsMixerState {
    val ring = TtsPcmRing()

    /** true면 마이크 성분만 제거하고 TTS는 그대로 보낸다. */
    @Volatile
    var micMuted = false
}

/**
 * 마이크 입력에 TTS를 섞는다. [process]는 녹음 스레드에서만 호출한다.
 * 상수와 계산은 webrtc-patch의 tts_mic_mixer.cc와 같다.
 */
class TtsMicMixer(private val ring: TtsPcmRing) {
    private val resetRequested = AtomicBoolean(true)
    private val tts = ShortArray(BLOCK_SAMPLES)

    private var micOpen = 0f // 음소거 페이드. 0이면 마이크 없음
    private var ttsEnvelope = 0f // TTS 음량과 마이크 덕킹
    private var filterMix = 0f // 필터를 거친 신호의 비율
    private val previousInput = FloatArray(MAX_CHANNELS)
    private val previousOutput = FloatArray(MAX_CHANNELS)

    /** 다음 [process]에서 이전 통화의 상태를 버리고, 페이드 없이 현재 음소거 상태로 시작한다. */
    fun reset() = resetRequested.set(true)

    /** [audio]는 채널이 교차된 PCM이며 결과를 같은 자리에 쓴다. */
    fun process(audio: ShortArray, frames: Int, channels: Int, sampleRate: Int, micMuted: Boolean) {
        if (resetRequested.getAndSet(false)) {
            micOpen = if (micMuted) 0f else 1f
            ttsEnvelope = 0f
            filterMix = 0f
            clearFilter()
        }
        if (channels !in 1..MAX_CHANNELS) {
            if (micMuted) audio.fill(0, 0, frames * channels)
            return
        }
        val rate = if (sampleRate > 0) sampleRate else 16000
        val blockFrames = BLOCK_SAMPLES / channels
        var done = 0
        while (done < frames) {
            val count = minOf(frames - done, blockFrames)
            processBlock(audio, done * channels, count, channels, rate, micMuted)
            done += count
        }
    }

    private fun processBlock(
        audio: ShortArray,
        offset: Int,
        frames: Int,
        channels: Int,
        sampleRate: Int,
        micMuted: Boolean
    ) {
        val ttsFrames = ring.pop(tts, frames * channels, channels) / channels
        val attackStep = 1f / maxOf(sampleRate / 200, 1) // 5ms
        // 짧은 공백 뒤 이어지는 TTS가 다시 작게 시작하지 않도록 천천히 내린다.
        val releaseStep = 1f / maxOf(sampleRate / 10, 1) // 100ms
        val muteStep = 1f / maxOf(sampleRate / 100, 1) // 10ms
        val dt = 1f / sampleRate
        val rc = 1f / (2f * 3.14159265f * 70f)
        val highPassAlpha = rc / (rc + dt)

        for (frame in 0 until frames) {
            val index = offset + frame * channels
            micOpen = if (micMuted) maxOf(micOpen - muteStep, 0f) else minOf(micOpen + muteStep, 1f)

            val ttsActive = frame < ttsFrames
            if (ttsActive) {
                ttsEnvelope = minOf(ttsEnvelope + attackStep, 1f)
                filterMix = 1f
            } else {
                ttsEnvelope = maxOf(ttsEnvelope - releaseStep, 0f)
                filterMix = maxOf(filterMix - releaseStep, 0f)
                if (filterMix == 0f) {
                    clearFilter()
                    if (micOpen < 1f) {
                        for (ch in 0 until channels) {
                            audio[index + ch] = toPcm16(audio[index + ch] * micOpen)
                        }
                    }
                    continue
                }
            }

            val micGain = (1f - (1f - MIC_GAIN_WITH_TTS) * ttsEnvelope) * micOpen
            for (ch in 0 until channels) {
                var input = audio[index + ch] * micGain
                if (ttsActive) input += tts[frame * channels + ch] * TTS_GAIN * ttsEnvelope

                // 낮은 웅웅거림과 DC를 제거하는 고역 필터.
                var mixed = highPassAlpha * (previousOutput[ch] + input - previousInput[ch])
                previousInput[ch] = input
                previousOutput[ch] = mixed

                if (mixed > SOFT_LIMIT) {
                    mixed = SOFT_LIMIT + (mixed - SOFT_LIMIT) * 0.2f
                } else if (mixed < -SOFT_LIMIT) {
                    mixed = -SOFT_LIMIT + (mixed + SOFT_LIMIT) * 0.2f
                }
                if (!ttsActive) mixed = input + (mixed - input) * filterMix
                audio[index + ch] = toPcm16(mixed)
            }
        }
    }

    private fun clearFilter() {
        previousInput.fill(0f)
        previousOutput.fill(0f)
    }

    private fun toPcm16(value: Float): Short = value.coerceIn(-32768f, 32767f).toInt().toShort()

    private companion object {
        const val MAX_CHANNELS = 2
        const val BLOCK_SAMPLES = 960
        const val MIC_GAIN_WITH_TTS = 0.28f
        const val TTS_GAIN = 0.92f
        const val SOFT_LIMIT = 27000f
    }
}
