package org.duckdns.dorandoran.callaiassistant.voiceclone

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.duckdns.dorandoran.callaiassistant.BuildConfig
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.concurrent.Executors

/**
 * 휴대폰 안에서 목소리를 등록하고, 글을 그 목소리로 바꾼다. 녹음과 음색 값은 기기 밖으로 나가지 않는다.
 * MeloTTS가 기본 음성을 만들고 OpenVoice V2가 음색만 바꾼다. 말투와 억양은 기본 음성을 따른다.
 * 모델은 빌드할 때 넣은 경우에만 있다(README 참고).
 *
 * 모델을 올리고, 쓰고, 내리는 일은 스레드 하나에서 차례로 한다.
 */
object OnDeviceVoice {
    private const val TAG = "OnDeviceVoice"
    private const val DIR = "on-device-voice"
    private const val BASE = "base.onnx"
    private const val TONE = "tone.onnx"
    private const val CONVERT = "convert.onnx"
    const val SAMPLE_RATE = 22050
    private const val BASE_SAMPLE_RATE = 44100
    private const val TONE_SIZE = 256

    // 통화 오디오와 화면보다 뒤로 미룬다. 추론 스레드는 세션을 만드는 스레드의 우선순위를 물려받는다.
    private const val THREAD_PRIORITY = 4
    private const val MIN_ENROLL_SECONDS = 3
    private const val NOISE = 0.6f
    private const val NOISE_W = 0.8f
    private const val TAU = 0.3f

    // 길면 메모리를 많이 쓰므로 나눠서 바꾼다. 앞뒤를 겹쳐 한 번에 바꾼 것과 같은 소리를 낸다.
    private const val HOP = 256
    private const val CHUNK = 258 * HOP
    private const val CONTEXT = 52 * HOP

    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(THREAD_PRIORITY)
            task.run()
        }, "on-device-voice")
    }

    private class Synthesizer(
        val base: OrtSession,
        val convert: OrtSession,
        val text: KoreanSpeechText,
        val symbols: Map<String, Long>,
        val sourceTone: FloatArray
    )

    // worker에서만 읽고 쓴다.
    private var synthesizer: Synthesizer? = null

    @Volatile
    private var broken = false

    // 이 통화에서 한 번 시간을 넘겼으면 다시 기다리게 하지 않는다.
    @Volatile
    private var tooSlow = false

    val isSupported: Boolean
        get() = BuildConfig.ON_DEVICE_VOICE && Process.is64Bit()

    /** 통화가 시작될 때 모델을 미리 올린다. 바로 돌아온다. */
    fun prepare(context: Context) {
        if (!canSpeak()) return
        val app = context.applicationContext
        worker.execute { load(app) }
    }

    /** 통화가 끝나면 부른다. 만드는 중이면 끝난 뒤에 내린다. */
    fun release() {
        tooSlow = false
        if (!isSupported) return
        worker.execute {
            val loaded = synthesizer ?: return@execute
            synthesizer = null
            loaded.base.close()
            loaded.convert.close()
            Log.i(TAG, "released: nativeHeapMb=${nativeHeapMb()}")
        }
    }

    /** 녹음에서 음색 값을 뽑는다. 말소리가 너무 짧거나 모델을 쓸 수 없으면 null. */
    suspend fun extractTone(context: Context, recordings: List<File>): FloatArray? {
        if (!isSupported) return null
        val app = context.applicationContext
        return onWorker(ENROLL_TIMEOUT_MS) { options ->
            val started = SystemClock.elapsedRealtime()
            val audio = VoiceAudio.concat(
                recordings.map { VoiceAudio.trim(VoiceAudio.decode(it, SAMPLE_RATE), SAMPLE_RATE) }
            )
            if (audio.size < MIN_ENROLL_SECONDS * SAMPLE_RATE) return@onWorker null
            // 10초 안팎으로 나눠 뽑은 값의 평균을 쓴다.
            val parts = maxOf(1, (audio.size + 5 * SAMPLE_RATE) / (10 * SAMPLE_RATE))
            val tone = FloatArray(TONE_SIZE)
            session(app, TONE).use { session ->
                repeat(parts) { i ->
                    val part = audio.copyOfRange(audio.size * i / parts, audio.size * (i + 1) / parts)
                    OnnxTensor.createTensor(environment, FloatBuffer.wrap(part), longArrayOf(1, part.size.toLong())).use { wav ->
                        session.run(mapOf("wav" to wav), options).use { result ->
                            (result[0] as OnnxTensor).floatBuffer.toArray().forEachIndexed { k, v -> tone[k] += v / parts }
                        }
                    }
                }
            }
            tone.also {
                Log.i(TAG, "enrolled: audioMs=${audio.size * 1000L / SAMPLE_RATE} ms=${SystemClock.elapsedRealtime() - started}")
            }.takeIf { values -> values.all { it.isFinite() } }
        }
    }

    /** [text]를 [tone]의 목소리로 만든다. 쓸 수 없거나 너무 오래 걸리면 null. */
    suspend fun synthesize(
        context: Context,
        text: String,
        tone: FloatArray,
        timeoutMs: Long = timeoutMs(text)
    ): FloatArray? {
        if (!canSpeak()) return null
        val app = context.applicationContext
        val started = SystemClock.elapsedRealtime()
        val audio = onWorker(timeoutMs) { options ->
            val models = load(app) ?: return@onWorker null
            val ready = SystemClock.elapsedRealtime()
            val parts = splitSentences(text).mapNotNull { speak(models, it, tone, options) }
            if (parts.isEmpty()) return@onWorker null
            VoiceAudio.concat(parts).also {
                // 속도 확인용. 글은 남기지 않는다.
                Log.i(
                    TAG,
                    "synthesized: chars=${text.length} audioMs=${it.size * 1000L / SAMPLE_RATE} " +
                        "waitMs=${ready - started} ms=${SystemClock.elapsedRealtime() - ready} nativeHeapMb=${nativeHeapMb()}"
                )
            }
        }
        if (audio == null && SystemClock.elapsedRealtime() - started >= timeoutMs) {
            tooSlow = true
            Log.w(TAG, "synthesize timeout: chars=${text.length}")
        }
        return audio
    }

    private fun canSpeak() = isSupported && !broken && !tooSlow

    /** 시간이 넘으면 추론을 멈추고 null을 돌려준다. */
    private suspend fun <T : Any> onWorker(timeoutMs: Long, block: (OrtSession.RunOptions) -> T?): T? {
        val result = CompletableDeferred<T?>()
        val options = OrtSession.RunOptions()
        val lock = Any()
        var closed = false
        worker.execute {
            try {
                if (!result.isCancelled) result.complete(block(options))
            } catch (e: Throwable) {
                Log.w(TAG, "failed: ${e.javaClass.simpleName}")
                result.complete(null)
            } finally {
                synchronized(lock) {
                    closed = true
                    options.close()
                }
            }
        }
        try {
            return withTimeoutOrNull(timeoutMs) { result.await() }
        } finally {
            if (!result.isCompleted) {
                result.cancel()
                synchronized(lock) { if (!closed) options.setTerminate(true) }
            }
        }
    }

    private fun speak(models: Synthesizer, text: String, tone: FloatArray, options: OrtSession.RunOptions): FloatArray? {
        val phonemes = models.text.phonemes(text).mapNotNull { models.symbols[it] }
        if (phonemes.isEmpty()) return null
        val ids = interleave(listOf(0L) + phonemes + 0L)
        val tones = interleave(List(phonemes.size + 2) { KOREAN_TONE })
        val shape = longArrayOf(1, ids.size.toLong())
        val base = tensors(
            "x" to OnnxTensor.createTensor(environment, LongBuffer.wrap(ids), shape),
            "tone" to OnnxTensor.createTensor(environment, LongBuffer.wrap(tones), shape),
            "noise" to scalar(NOISE), "length" to scalar(1f), "noisew" to scalar(NOISE_W)
        ) { models.base.run(it, options).use { out -> (out[0] as OnnxTensor).floatBuffer.toArray() } }
        return convert(models, VoiceAudio.resample(base, BASE_SAMPLE_RATE, SAMPLE_RATE), tone, options)
    }

    private fun convert(models: Synthesizer, audio: FloatArray, tone: FloatArray, options: OrtSession.RunOptions): FloatArray {
        val size = audio.size / HOP * HOP
        val parts = ArrayList<FloatArray>()
        var start = 0
        while (start < size) {
            // 마지막 조각이 아주 짧게 남지 않게 한다.
            val end = if (size - start < CHUNK * 3 / 2) size else start + CHUNK
            val from = maxOf(0, start - CONTEXT)
            val part = audio.copyOfRange(from, minOf(audio.size, end + CONTEXT))
            val toneShape = longArrayOf(1, TONE_SIZE.toLong(), 1)
            val out = tensors(
                "wav" to OnnxTensor.createTensor(environment, FloatBuffer.wrap(part), longArrayOf(1, part.size.toLong())),
                "src" to OnnxTensor.createTensor(environment, FloatBuffer.wrap(models.sourceTone), toneShape),
                "tgt" to OnnxTensor.createTensor(environment, FloatBuffer.wrap(tone), toneShape),
                "tau" to scalar(TAU)
            ) { models.convert.run(it, options).use { r -> (r[0] as OnnxTensor).floatBuffer.toArray() } }
            parts += out.copyOfRange(start - from, minOf(out.size, end - from))
            start = end
        }
        return VoiceAudio.concat(parts)
    }

    private fun load(context: Context): Synthesizer? {
        synthesizer?.let { return it }
        if (broken) return null
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        val freeBytes = memory.availMem - memory.threshold
        if (memory.lowMemory || freeBytes < REQUIRED_FREE_BYTES) {
            Log.w(TAG, "not enough memory: freeMb=${freeBytes shr 20}")
            return null
        }
        val started = SystemClock.elapsedRealtime()
        var base: OrtSession? = null
        return try {
            val symbols = context.assets.open("$DIR/symbols.txt").bufferedReader().useLines { lines ->
                lines.filter { it.isNotEmpty() }.associate { it.substringBefore('\t') to it.substringAfter('\t').toLong() }
            }
            val sourceTone = context.assets.open("$DIR/base_tone.bin").use { it.readBytes() }.toFloats()
            val text = KoreanSpeechText.load(context)
            base = session(context, BASE)
            Synthesizer(base, session(context, CONVERT), text, symbols, sourceTone).also {
                synthesizer = it
                Log.i(TAG, "loaded: ms=${SystemClock.elapsedRealtime() - started} nativeHeapMb=${nativeHeapMb()}")
            }
        } catch (e: Throwable) {
            base?.close()
            broken = true
            Log.w(TAG, "load failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

    /**
     * ONNX Runtime은 APK 안의 모델을 바로 읽지 못하므로 앱 전용 저장소에 풀어 둔다.
     * 앱을 업데이트하면 폴더 이름이 바뀌어 새로 푼다.
     */
    private fun modelFile(context: Context, name: String): File {
        val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val folder = File(context.noBackupFilesDir, "$DIR-$updated")
        if (!folder.isDirectory) {
            deleteModelFiles(context)
            folder.mkdirs()
        }
        val target = File(folder, name)
        if (!target.isFile) {
            // 복사가 끊겨도 깨진 파일이 남지 않게 한다.
            val part = File(folder, "$name.part")
            context.assets.open("$DIR/$name").use { input -> part.outputStream().use { input.copyTo(it, 1 shl 18) } }
            if (!part.renameTo(target)) throw IOException("cannot save $name")
        }
        return target
    }

    private fun deleteModelFiles(context: Context) {
        context.noBackupFilesDir.listFiles()?.filter { it.name.startsWith("$DIR-") }?.forEach { it.deleteRecursively() }
    }

    /** 등록한 목소리를 지웠을 때 부른다. 모델을 내리고 풀어 둔 파일도 지운다. */
    fun clear(context: Context) {
        if (!isSupported) return
        val app = context.applicationContext
        release()
        worker.execute { deleteModelFiles(app) }
    }

    private fun session(context: Context, name: String): OrtSession =
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads((Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4))
            // 문장마다 길이가 달라 메모리를 잡아 두면 계속 늘어난다.
            options.setCPUArenaAllocator(false)
            options.setMemoryPatternOptimization(false)
            environment.createSession(modelFile(context, name).path, options)
        }

    private fun scalar(value: Float) = OnnxTensor.createTensor(environment, FloatBuffer.wrap(floatArrayOf(value)), longArrayOf(1))

    private fun <T> tensors(vararg inputs: Pair<String, OnnxTensor>, run: (Map<String, OnnxTensor>) -> T): T =
        try {
            run(mapOf(*inputs))
        } finally {
            inputs.forEach { it.second.close() }
        }

    /** 모델은 기호 사이마다 빈칸(0)을 넣어 학습했다. */
    private fun interleave(values: List<Long>) = LongArray(values.size * 2 + 1) { if (it % 2 == 1) values[it / 2] else 0L }

    /** 문장마다 나누고, 아주 긴 문장은 쉼표나 띄어쓰기에서 한 번 더 나눈다. */
    internal fun splitSentences(text: String): List<String> =
        text.split(Regex("""(?<=[.!?])\s+|\n+""")).flatMap(::splitLong).map { it.trim() }.filter { it.isNotEmpty() }

    private fun splitLong(text: String): List<String> {
        if (text.length <= MAX_PART) return listOf(text)
        val head = text.take(MAX_PART)
        val at = listOf(head.lastIndexOf(','), head.lastIndexOf(' ')).firstOrNull { it >= MAX_PART / 3 } ?: (MAX_PART - 1)
        return listOf(text.substring(0, at + 1)) + splitLong(text.substring(at + 1))
    }

    private fun FloatBuffer.toArray() = FloatArray(remaining()).also { get(it) }

    internal fun ByteArray.toFloats(): FloatArray =
        ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().let { buffer -> FloatArray(buffer.remaining()).also { buffer.get(it) } }

    internal fun timeoutMs(text: String): Long = (6_000L + text.length * 150L).coerceAtMost(20_000L)

    private fun nativeHeapMb() = Debug.getNativeHeapAllocatedSize() shr 20

    private const val MAX_PART = 60
    private const val KOREAN_TONE = 11L
    private const val ENROLL_TIMEOUT_MS = 30_000L
    private const val REQUIRED_FREE_BYTES = 900L * 1024 * 1024
}
