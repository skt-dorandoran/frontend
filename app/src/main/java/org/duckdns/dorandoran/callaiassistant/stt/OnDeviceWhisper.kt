package org.duckdns.dorandoran.callaiassistant.stt

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.duckdns.dorandoran.callaiassistant.BuildConfig
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * 구음장애 음성으로 학습한 Whisper를 휴대폰 안에서 실행한다. AI 보정에서만 쓴다.
 * 모델은 빌드할 때 넣은 경우에만 있다(README 참고). 없거나 쓸 수 없으면 [Result.Unavailable]이다.
 *
 * 모델을 올리고, 받아쓰고, 내리는 일을 스레드 하나에서 차례로 한다. 네이티브 추론은 도중에 멈출 수 없으므로
 * 시간이 넘으면 기다리기만 그만두고, 끝날 때까지 다음 요청은 받지 않는다.
 */
object OnDeviceWhisper {
    sealed interface Result {
        class Text(val text: String) : Result
        data object Unavailable : Result
        data object TimedOut : Result
    }

    private const val TAG = "OnDeviceWhisper"
    private const val DIR = "on-device-stt"
    private const val ENCODER = "$DIR/encoder.onnx"
    private const val DECODER = "$DIR/decoder.onnx"
    private const val TOKENS = "$DIR/tokens.txt"

    // sherpa-onnx는 한 번에 29.5초까지만 받고 나머지를 버린다.
    private const val MAX_SEGMENT_SECONDS = 28

    // 통화 오디오와 화면보다 뒤로 미루되, 느린 코어로만 밀리는 백그라운드 등급(10)보다는 높게 둔다.
    private const val THREAD_PRIORITY = 4

    // 추론 스레드는 모델을 올리는 스레드의 우선순위를 물려받는다.
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(THREAD_PRIORITY)
            task.run()
        }, "on-device-whisper")
    }
    private val running = AtomicInteger()

    // worker에서만 읽고 쓴다.
    private var recognizer: OfflineRecognizer? = null

    @Volatile
    private var broken = false

    // 이 통화에서 한 번 시간을 넘겼으면 다시 기다리게 하지 않는다.
    @Volatile
    private var tooSlow = false

    /** 말하는 동안 모델을 미리 올린다. 바로 돌아온다. */
    fun prepare(context: Context) {
        if (!canUse()) return
        val app = context.applicationContext
        worker.execute { load(app) }
    }

    suspend fun transcribe(
        context: Context,
        recording: SpeechRecording,
        timeoutMs: Long = timeoutMs(recording.durationMs)
    ): Result {
        if (!canUse()) return Result.Unavailable
        if (!running.compareAndSet(0, 1)) return Result.Unavailable
        val app = context.applicationContext
        val result = CompletableDeferred<Result>()
        worker.execute {
            try {
                result.complete(load(app)?.let { decode(it, recording) } ?: Result.Unavailable)
            } catch (e: Throwable) {
                Log.w(TAG, "decode failed: ${e.javaClass.simpleName}")
                result.complete(Result.Unavailable)
            } finally {
                running.set(0)
            }
        }
        return withTimeoutOrNull(timeoutMs) { result.await() } ?: run {
            tooSlow = true
            Log.w(TAG, "decode timeout: audioMs=${recording.durationMs}")
            Result.TimedOut
        }
    }

    /** 통화가 끝나면 부른다. 받아쓰는 중이면 끝난 뒤에 내린다. */
    fun release() {
        tooSlow = false
        if (!BuildConfig.ON_DEVICE_STT) return
        worker.execute {
            recognizer?.release() ?: return@execute
            recognizer = null
            Log.i(TAG, "released: nativeHeapMb=${nativeHeapMb()}")
        }
    }

    private fun canUse() = BuildConfig.ON_DEVICE_STT && !broken && !tooSlow && Process.is64Bit()

    private fun load(context: Context): OfflineRecognizer? {
        recognizer?.let { return it }
        if (broken) return null
        // 네이티브 쪽은 파일이 없거나 메모리가 모자라면 예외 없이 앱을 끝내므로 먼저 확인한다.
        val modelBytes = modelBytes(context)
        if (modelBytes == null) {
            broken = true
            Log.w(TAG, "model files missing")
            return null
        }
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val freeBytes = memory.availMem - memory.threshold
        if (memory.lowMemory || freeBytes < modelBytes * MEMORY_FACTOR) {
            Log.w(TAG, "not enough memory: freeMb=${freeBytes shr 20}")
            return null
        }
        val started = SystemClock.elapsedRealtime()
        return try {
            OfflineRecognizer(context.assets, config()).also {
                recognizer = it
                Log.i(TAG, "loaded: ms=${SystemClock.elapsedRealtime() - started} nativeHeapMb=${nativeHeapMb()}")
            }
        } catch (e: Throwable) {
            broken = true
            Log.w(TAG, "load failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun modelBytes(context: Context): Long? = try {
        listOf(ENCODER, DECODER, TOKENS).sumOf { path ->
            context.assets.open(path).use { it.available().toLong() }.also { check(it > 0) }
        }
    } catch (_: Exception) {
        null
    }

    private fun config() = OfflineRecognizerConfig(
        featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
        modelConfig = OfflineModelConfig(
            whisper = OfflineWhisperModelConfig(
                encoder = ENCODER,
                decoder = DECODER,
                language = "ko",
                task = "transcribe",
                tailPaddings = TAIL_PADDINGS
            ),
            tokens = TOKENS,
            modelType = "whisper",
            numThreads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        ),
        // 이 버전의 Whisper는 greedy만 지원하고, 다른 값이면 앱이 종료된다.
        decodingMethod = "greedy_search"
    )

    private fun decode(recognizer: OfflineRecognizer, recording: SpeechRecording): Result {
        val started = SystemClock.elapsedRealtime()
        val segments = SpeechSegments.split(recording, MAX_SEGMENT_SECONDS)
        val texts = segments.map { range ->
            val stream = recognizer.createStream()
            try {
                stream.acceptWaveform(padded(recording, range), recording.sampleRate)
                recognizer.decode(stream)
                decodeByteTokens(recognizer.getResult(stream).text).trim()
            } finally {
                stream.release()
            }
        }
        val speechMs = segments.sumOf { it.count() } * 1000L / recording.sampleRate
        // 속도 확인용. 받아쓴 글과 음성은 남기지 않는다.
        Log.i(
            TAG,
            "decoded: audioMs=${recording.durationMs} speechMs=$speechMs segments=${segments.size} " +
                "ms=${SystemClock.elapsedRealtime() - started} nativeHeapMb=${nativeHeapMb()}"
        )
        // 한 구간이라도 비면 말의 일부가 빠진 것이므로 쓰지 않는다.
        if (texts.isEmpty() || texts.any { it.isBlank() }) return Result.Unavailable
        val text = texts.joinToString(" ")
        return if (isRunaway(text, speechMs)) Result.Unavailable else Result.Text(text)
    }

    private fun padded(recording: SpeechRecording, range: IntRange): FloatArray {
        val size = range.last - range.first + 1
        val padding = minOf(PADDING_SECONDS * recording.sampleRate, MAX_INPUT_SECONDS * recording.sampleRate - size)
        return FloatArray(size + padding.coerceAtLeast(0)) { i ->
            if (i < size) recording.samples[range.first + i] / 32768f else 0f
        }
    }

    /**
     * 모델의 토큰 파일은 바이트 하나를 글자 하나(U+0100 + 값)로 적어 두었다.
     * 이 버전의 sherpa-onnx가 토큰 여러 개로 나뉜 한글을 지우기 때문이다.
     */
    internal fun decodeByteTokens(text: String): String {
        val bytes = text.filter { it.code in 0x100..0x1FF }.map { (it.code - 0x100).toByte() }.toByteArray()
        return String(bytes, Charsets.UTF_8).replace("\uFFFD", "")
    }

    /** 같은 말을 되풀이하면 사람이 말할 수 있는 것보다 글이 길어진다. */
    internal fun isRunaway(text: String, speechMs: Long): Boolean =
        text.count { !it.isWhitespace() } > 15 + speechMs * 12 / 1000

    internal fun timeoutMs(audioMs: Long): Long = (8_000 + audioMs / 2).coerceAtMost(20_000)

    private fun nativeHeapMb() = Debug.getNativeHeapAllocatedSize() shr 20

    // 받아쓰는 동안 늘어난 메모리가 모델 파일 크기의 약 3.6배였다(안드로이드 에뮬레이터).
    private const val MEMORY_FACTOR = 4
    private const val TAIL_PADDINGS = 1000
    private const val PADDING_SECONDS = 0
    private const val MAX_INPUT_SECONDS = 29
}
