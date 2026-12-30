package org.duckdns.dorandoran.callaiassistant.webrtc

import android.content.Context
import android.media.AudioFormat
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.webrtc.audio.AudioDeviceModule
import org.webrtc.audio.JavaAudioDeviceModule

/**
 * Custom AudioDeviceModule: 녹음 버퍼가 WebRTC로 넘어가기 전에 마이크와 TTS를 믹싱
 * - 에코 캔슬러 활성화 유지
 * - TTS 음성을 TtsPcmRing에 저장
 * - 마이크 샘플이 올 때마다 AudioBufferCallback에서 믹싱
 */
class CustomAudioDeviceModule private constructor(
    private val context: Context,
    private val nativeAudioDeviceModule: AudioDeviceModule
) : AudioDeviceModule by nativeAudioDeviceModule {

    companion object {
        private const val TAG = "CustomAudioDeviceModule"
        // WebRTC Android audio processing path typically runs at 48kHz.
        // Feeding 8kHz PCM here makes queued TTS drain ~6x too fast on the send path.
        private const val WEBRTC_SAMPLE_RATE = 48000
        @Volatile
        private var lastCaptureSampleRate: Int = WEBRTC_SAMPLE_RATE
        @Volatile
        private var lastCaptureChannelCount: Int = 1
        @Volatile
        private var micSamplesListener: ((data: ByteArray, sampleRate: Int, channelCount: Int, bitsPerSample: Int) -> Unit)? = null
        private val ttsInjectScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        // 취소된 주입 작업이 큐를 비운 뒤에 이전 TTS를 넣지 않도록, 넣기와 비우기를 함께 보호한다.
        private val ttsQueueLock = Any()
        private var ttsInjectJob: Job? = null
        
        /**
         * TTS PCM 데이터 주입 (Float를 Short로 변환 후 큐에 전달)
         */
        fun injectTtsPcm(samples: FloatArray, sampleRate: Int) {
            val ttsGain = 1.35f
            // Float → Short 변환
            val shortSamples = ShortArray(samples.size) { i ->
                ((samples[i] * ttsGain) * Short.MAX_VALUE).coerceIn(
                    Short.MIN_VALUE.toFloat(),
                    Short.MAX_VALUE.toFloat()
                ).toInt().toShort()
            }

            val targetSampleRate = lastCaptureSampleRate.takeIf { it in 8000..96000 } ?: WEBRTC_SAMPLE_RATE
            val targetChannelCount = lastCaptureChannelCount.coerceIn(1, 2)

            // 리샘플링 (TTS source -> 현재 WebRTC capture rate)
            val resampled = if (sampleRate != targetSampleRate) {
                resample(shortSamples, sampleRate, targetSampleRate)
            } else {
                shortSamples
            }
            // 믹서가 capture 샘플 수(len)를 기준으로 pop하므로 채널 수를 맞춘다.
            val channelMatched = if (targetChannelCount == 1) {
                resampled
            } else {
                val expanded = ShortArray(resampled.size * targetChannelCount)
                var dst = 0
                for (sample in resampled) {
                    repeat(targetChannelCount) {
                        expanded[dst++] = sample
                    }
                }
                expanded
            }

            synchronized(ttsQueueLock) {
                val previousJob = ttsInjectJob
                ttsInjectJob = launchTtsInjection(previousJob, channelMatched, sampleRate, targetSampleRate, targetChannelCount)
            }
        }

        private fun launchTtsInjection(
            previousJob: Job?,
            channelMatched: ShortArray,
            sampleRate: Int,
            targetSampleRate: Int,
            targetChannelCount: Int
        ): Job =
            ttsInjectScope.launch {
                if (previousJob != null && previousJob.isActive) {
                    previousJob.cancelAndJoin()
                }
                // 새 TTS가 시작되면 이전 잔여 큐는 비워 꼬임을 방지한다.
                synchronized(ttsQueueLock) {
                    ensureActive()
                    TtsMixerState.ring.clear()
                }

                // Push in paced 20ms chunks to avoid queue overflow/drop.
                val chunkSamples = ((targetSampleRate * targetChannelCount) / 50).coerceAtLeast(1) // 20ms
                val maxBufferedSamples = ((targetSampleRate * targetChannelCount) / 4).coerceAtLeast(chunkSamples) // 250ms

                var offset = 0
                var pushed = 0
                while (offset < channelMatched.size) {
                    while (TtsMixerState.ring.available > maxBufferedSamples) {
                        delay(5)
                    }
                    val len = minOf(chunkSamples, channelMatched.size - offset)
                    val chunk = channelMatched.copyOfRange(offset, offset + len)
                    synchronized(ttsQueueLock) {
                        ensureActive()
                        TtsMixerState.ring.push(chunk)
                    }
                    offset += len
                    pushed += len
                    delay(20)
                }

                Log.d(
                    TAG,
                    "✅ TTS PCM streamed: $pushed/${channelMatched.size} samples @${targetSampleRate}Hz ch=$targetChannelCount " +
                        "(source=$sampleRate Hz, queue=${TtsMixerState.ring.available})"
                )
            }
        
        /**
         * 간단한 리샘플링 (Linear interpolation)
         */
        private fun resample(input: ShortArray, inputRate: Int, outputRate: Int): ShortArray {
            val ratio = inputRate.toFloat() / outputRate
            val outputSize = (input.size / ratio).toInt()
            val output = ShortArray(outputSize)
            
            for (i in output.indices) {
                val srcIndex = i * ratio
                val srcIndexInt = srcIndex.toInt()
                if (srcIndexInt + 1 < input.size) {
                    val frac = srcIndex - srcIndexInt
                    output[i] = (input[srcIndexInt] * (1 - frac) + input[srcIndexInt + 1] * frac).toInt().toShort()
                } else if (srcIndexInt < input.size) {
                    output[i] = input[srcIndexInt]
                }
            }
            
            return output
        }
        
        /**
         * TTS 큐 초기화
         */
        fun clearTtsQueue() {
            synchronized(ttsQueueLock) {
                ttsInjectJob?.cancel()
                ttsInjectJob = null
                TtsMixerState.ring.clear()
            }
            Log.d(TAG, "TTS queue cleared (inject job canceled)")
        }

        /** [listener]가 받는 data는 다음 호출에서 다시 쓰므로 콜백 안에서 처리하거나 복사한다. */
        fun setMicSamplesListener(
            listener: ((data: ByteArray, sampleRate: Int, channelCount: Int, bitsPerSample: Int) -> Unit)?
        ) {
            micSamplesListener = listener
            Log.d(TAG, if (listener == null) "Mic samples listener cleared" else "Mic samples listener registered")
        }
        
        /**
         * Builder
         */
        fun builder(context: Context): Builder {
            return Builder(context)
        }
    }
    
    class Builder(private val context: Context) {
        private var useHardwareAcousticEchoCanceler = true
        private var useHardwareNoiseSuppressor = true
        private var audioSource = MediaRecorder.AudioSource.VOICE_COMMUNICATION
        
        fun setUseHardwareAcousticEchoCanceler(use: Boolean): Builder {
            useHardwareAcousticEchoCanceler = use
            return this
        }
        
        fun setUseHardwareNoiseSuppressor(use: Boolean): Builder {
            useHardwareNoiseSuppressor = use
            return this
        }

        fun setAudioSource(source: Int): Builder {
            audioSource = source
            return this
        }
        
        fun createAudioDeviceModule(): CustomAudioDeviceModule {
            val capture = MicCaptureProcessor(TtsMicMixer(TtsMixerState.ring)) { TtsMixerState.micMuted }
            // JavaAudioDeviceModule 생성
            val javaAudioModule = JavaAudioDeviceModule.builder(context)
                .setAudioSource(audioSource)
                // 트랙이 꺼져도 녹음을 멈추지 않는다. 녹음이 멈추면 TTS도 나가지 않는다.
                .setStopRecordingOnMute(false)
                .setAudioBufferCallback { buffer, audioFormat, channelCount, sampleRate, bytesRead, captureTimeNs ->
                    lastCaptureSampleRate = sampleRate
                    lastCaptureChannelCount = channelCount.coerceAtLeast(1)
                    capture.process(
                        buffer = buffer,
                        isPcm16 = audioFormat == AudioFormat.ENCODING_PCM_16BIT,
                        channels = channelCount,
                        sampleRate = sampleRate,
                        bytesRead = bytesRead,
                        keepRaw = micSamplesListener != null
                    )
                    captureTimeNs
                }
                // 버퍼를 WebRTC에 넘긴 뒤 호출된다. 송신이 늦어지지 않도록 STT 처리는 여기서 한다.
                // samples에는 TTS가 섞여 있으므로 섞기 전에 복사한 원음을 쓴다.
                .setSamplesReadyCallback { samples ->
                    val raw = capture.takeRaw() ?: return@setSamplesReadyCallback
                    micSamplesListener?.invoke(raw, samples.sampleRate, samples.channelCount, 16)
                }
                .setAudioRecordStateCallback(object : JavaAudioDeviceModule.AudioRecordStateCallback {
                    // 녹음 스레드에서 첫 버퍼보다 먼저 호출된다. 이전 통화의 TTS와 믹서 상태를 비운다.
                    override fun onWebRtcAudioRecordStart() {
                        TtsMixerState.ring.clear()
                        capture.reset()
                    }

                    override fun onWebRtcAudioRecordStop() = Unit
                })
                .setUseHardwareAcousticEchoCanceler(useHardwareAcousticEchoCanceler)
                .setUseHardwareNoiseSuppressor(useHardwareNoiseSuppressor)
                .setAudioRecordErrorCallback(object : JavaAudioDeviceModule.AudioRecordErrorCallback {
                    override fun onWebRtcAudioRecordInitError(errorMessage: String?) {
                        Log.e(TAG, "AudioRecord init error: $errorMessage")
                    }
                    
                    override fun onWebRtcAudioRecordStartError(
                        errorCode: JavaAudioDeviceModule.AudioRecordStartErrorCode?,
                        errorMessage: String?
                    ) {
                        Log.e(TAG, "AudioRecord start error: $errorMessage")
                    }
                    
                    override fun onWebRtcAudioRecordError(errorMessage: String?) {
                        Log.e(TAG, "AudioRecord error: $errorMessage")
                    }
                })
                .createAudioDeviceModule()
            
            return CustomAudioDeviceModule(context, javaAudioModule)
        }
    }
    
    override fun release() {
        nativeAudioDeviceModule.release()
    }
}
