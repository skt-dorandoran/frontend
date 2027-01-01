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
import java.util.concurrent.atomic.AtomicInteger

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
    private const val FRONT = "front.onnx"
    private const val DECODER = "decoder.onnx"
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

    private const val HOP = 256
    private const val BASE_HOP = 512
    private const val LATENT_SIZE = 192

    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(THREAD_PRIORITY)
            task.run()
        }, "on-device-voice")
    }

    private class Synthesizer(
        val front: OrtSession,
        val decoder: OrtSession,
        val convert: OrtSession,
        val text: KoreanSpeechText,
        val symbols: Map<String, Long>,
        val sourceTone: FloatArray
    ) {
        fun close() = listOf(front, decoder, convert).forEach { it.close() }
    }

    // worker에서만 읽고 쓴다.
    private var synthesizer: Synthesizer? = null

    @Volatile
    private var broken = false

    // 연달아 느렸으면 통화 음성과 자막을 방해하지 않도록 잠시 쉬었다가 다시 해 본다.
    @Volatile
    private var slowInRow = 0

    @Volatile
    private var retryAt = 0L

    // 앱을 켠 뒤 기본 음성으로 넘긴 횟수. 로그로만 쓴다.
    private val fallbacks = AtomicInteger()

    // 속도는 기기마다 다르므로 모델을 올릴 때 재고, 쓸 때마다 고친다. worker에서만 쓴다.
    private val pacer = VoicePacer()

    val isSupported: Boolean
        get() = BuildConfig.ON_DEVICE_VOICE && Process.is64Bit()

    /** 전화를 거는 동안 모델을 미리 올리고 짧게 돌려 속도를 잰다. 바로 돌아온다. */
    fun prepare(context: Context) {
        if (!canSpeak()) return
        val app = context.applicationContext
        worker.execute { load(app) }
    }

    /** 통화가 끝나면 부른다. 만드는 중이면 끝난 뒤에 내린다. */
    fun release() {
        slowInRow = 0
        retryAt = 0
        if (!isSupported) return
        worker.execute {
            val loaded = synthesizer ?: return@execute
            synthesizer = null
            loaded.close()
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

    /**
     * [text]를 [tone]의 목소리로 만들어 만드는 대로 [play]에 넘긴다. [play]가 false를 돌려주면 멈춘다. 문장마다 끊기지 않을 만큼 모은 뒤 넘긴다.
     * 다 읽었으면 null, 아니면 기본 음성으로 읽어야 할 남은 글을 돌려준다.
     * 첫 소리까지 [startLimitMs]보다 오래 걸리면 시작하지 않고, 시작했으면 느려져도 끝까지 이 목소리로 읽는다.
     */
    suspend fun speak(
        context: Context,
        text: String,
        tone: FloatArray,
        startLimitMs: Long = START_LIMIT_MS,
        play: (FloatArray) -> Boolean
    ): String? {
        if (!canSpeak()) return text.also { countFallback("resting") }
        val app = context.applicationContext
        val speech = Speech(SystemClock.elapsedRealtime(), startLimitMs, play)
        val sentences = splitSentences(text)
        var done = 0
        val finished = onWorker(startLimitMs, speech) { options ->
            val models = load(app) ?: return@onWorker null
            speech.loadedAt = SystemClock.elapsedRealtime()
            for (sentence in sentences) {
                if (speech.stopped) break
                if (!speak(models, sentence, tone, options, speech, sentences.drop(done + 1))) return@onWorker false
                done++
            }
            speech.playHeld(inSentence = false)
        }
        if (finished == true) {
            slowInRow = 0
            // 속도 확인용. 글은 남기지 않는다.
            Log.i(TAG, "spoken: chars=${text.length} ${speech.summary()} nativeHeapMb=${nativeHeapMb()} peakMb=${peakMb()} fallbacks=${fallbacks.get()}")
            return null
        }
        if (!speech.started && (finished == false || speech.givenUp)) {
            if (++slowInRow >= MAX_SLOW_IN_ROW) retryAt = SystemClock.elapsedRealtime() + REST_MS
            countFallback("slow")
        } else {
            countFallback("failed")
        }
        // 읽다가 실패한 문장은 중간에 목소리가 바뀌지 않도록 처음부터 다시 읽는다.
        return sentences.drop(if (speech.started) done else 0).joinToString(" ").ifEmpty { null }
    }

    private fun countFallback(reason: String) {
        Log.w(TAG, "fallback: reason=$reason count=${fallbacks.incrementAndGet()} peakMb=${peakMb()}")
    }

    /** 글 하나를 들려주는 동안의 시간과 상태 */
    private class Speech(val requestedAt: Long, val startLimitMs: Long, private val play: (FloatArray) -> Boolean) {
        private val state = AtomicInteger(WAITING)
        val started get() = state.get() == STARTED
        val givenUp get() = state.get() == GIVEN_UP
        var stopped = false
            private set
        var loadedAt = requestedAt
        var frontMs = 0L
        var decodeMs = 0L
        var convertMs = 0L
        private var firstMs = 0L
        private var samples = 0L
        private var gaps = 0
        private var gapMs = 0L

        // 넘긴 소리를 다 들려주는 때
        private var playEnd = 0L

        /** 아직 들려주지 않고 남은 시간 */
        fun leadMs() = maxOf(0L, playEnd - SystemClock.elapsedRealtime())

        /** 이미 들려주기 시작했으면 false */
        fun giveUp(): Boolean = state.compareAndSet(WAITING, GIVEN_UP)

        /** 만들었지만 아직 넘기지 않은 소리 */
        val held = ArrayList<FloatArray>()

        /** 모아 둔 소리를 넘긴다. 기다리기를 그만둔 뒤면 false */
        fun playHeld(inSentence: Boolean): Boolean {
            if (held.isEmpty()) return true
            if (!started && !state.compareAndSet(WAITING, STARTED)) return false
            held.forEach { emit(it, inSentence) }
            held.clear()
            return true
        }

        private fun emit(audio: FloatArray, inSentence: Boolean) {
            val now = SystemClock.elapsedRealtime()
            if (samples == 0L) {
                firstMs = now - requestedAt
            } else if (inSentence && now > playEnd) {
                gaps++
                gapMs += now - playEnd
            }
            playEnd = maxOf(now, playEnd) + audio.size * 1000L / SAMPLE_RATE
            samples += audio.size
            // 통화가 끝나 재생이 멈췄으면 더 만들지 않는다.
            if (!stopped && !play(audio)) stopped = true
        }

        fun summary() = "audioMs=${samples * 1000 / SAMPLE_RATE} firstMs=$firstMs totalMs=${SystemClock.elapsedRealtime() - requestedAt} " +
            "waitMs=${loadedAt - requestedAt} frontMs=$frontMs decodeMs=$decodeMs convertMs=$convertMs gaps=$gaps gapMs=$gapMs"

        private companion object {
            const val WAITING = 0
            const val STARTED = 1
            const val GIVEN_UP = 2
        }
    }

    private fun canSpeak() = isSupported && !broken && SystemClock.elapsedRealtime() >= retryAt

    /** 시간이 넘으면 추론을 멈추고 null을 돌려준다. [speech]를 들려주기 시작했으면 끝날 때까지 기다린다. */
    private suspend fun <T : Any> onWorker(timeoutMs: Long, speech: Speech? = null, block: (OrtSession.RunOptions) -> T?): T? {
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
            withTimeoutOrNull(timeoutMs) { result.join() }
            if (!result.isCompleted && (speech == null || speech.giveUp())) return null
            return result.await()
        } finally {
            if (!result.isCompleted) {
                result.cancel()
                synchronized(lock) { if (!closed) options.setTerminate(true) }
            }
        }
    }

    /** 문장 하나를 만들어 들려준다. 너무 오래 걸려 시작하지 못하면 false. */
    private fun speak(
        models: Synthesizer,
        text: String,
        tone: FloatArray,
        options: OrtSession.RunOptions,
        speech: Speech,
        following: List<String> = emptyList()
    ): Boolean {
        val phonemes = models.text.phonemes(text).mapNotNull { models.symbols[it] }
        if (phonemes.isEmpty()) return true
        var at = SystemClock.elapsedRealtime()
        val latent = front(models, phonemes, options)
        speech.frontMs += SystemClock.elapsedRealtime() - at

        val frames = latent.size / LATENT_SIZE
        val pieces = pacer.plan(frames)
        val base = FloatArray(frames * HOP)
        var playing = false
        pieces.forEachIndexed { i, piece ->
            if (speech.stopped) return true
            at = SystemClock.elapsedRealtime()
            if (piece.decodeFrames > 0) decode(models, latent, piece, options).copyInto(base, piece.have * HOP)
            val decoded = SystemClock.elapsedRealtime()
            val audio = convert(models, base.copyOfRange(piece.convertFrom * HOP, piece.convertTo * HOP), tone, options)
            val converted = SystemClock.elapsedRealtime()
            speech.decodeMs += decoded - at
            speech.convertMs += converted - decoded
            pacer.record(piece.decodeFrames, decoded - at, piece.convertFrames, converted - decoded)

            val from = (piece.start - piece.convertFrom) * HOP
            speech.held += audio.copyOfRange(from, minOf(audio.size, from + (piece.end - piece.start) * HOP))
            if (!playing) {
                val heldMs = speech.held.sumOf { it.size } * 1000L / SAMPLE_RATE
                // 모아 둔 소리와 앞 문장의 남은 소리를 들려주는 동안 나머지를 만들 수 있으면 시작한다.
                val rest = pieces.drop(i + 1)
                var delayMs = pacer.startDelayMs(rest)
                if (!speech.started && following.isNotEmpty()) {
                    // 문장 사이가 너무 오래 비지 않도록 뒤 문장까지 생각해서 시작한다.
                    val later = following.flatMap { pacer.plan(it.length * FRAMES_PER_CHAR) }
                    delayMs = maxOf(delayMs, pacer.startDelayMs(rest + later) - MAX_PAUSE_MS)
                }
                val needMs = delayMs - heldMs - speech.leadMs()
                if (needMs > 0) {
                    val waited = converted - speech.requestedAt
                    if (!speech.started && waited + needMs > speech.startLimitMs) return false
                    return@forEachIndexed
                }
            }
            if (!speech.playHeld(inSentence = playing)) return false
            playing = true
        }
        return true
    }

    /** 글을 기본 음성의 잠재값으로 바꾼다. 소리의 길이는 여기서 정해진다. */
    private fun front(models: Synthesizer, phonemes: List<Long>, options: OrtSession.RunOptions): FloatArray {
        val ids = interleave(listOf(0L) + phonemes + 0L)
        val tones = interleave(List(phonemes.size + 2) { KOREAN_TONE })
        val shape = longArrayOf(1, ids.size.toLong())
        return tensors(
            "x" to OnnxTensor.createTensor(environment, LongBuffer.wrap(ids), shape),
            "tone" to OnnxTensor.createTensor(environment, LongBuffer.wrap(tones), shape),
            "noise" to scalar(NOISE), "length" to scalar(1f), "noisew" to scalar(NOISE_W)
        ) { run(models.front, it, options) }
    }

    /** 잠재값에서 기본 음성을 만들어 [VoicePacer.Piece.have]부터 [VoicePacer.Piece.convertTo]까지 돌려준다. */
    private fun decode(models: Synthesizer, latent: FloatArray, piece: VoicePacer.Piece, options: OrtSession.RunOptions): FloatArray {
        val frames = latent.size / LATENT_SIZE
        val size = piece.decodeTo - piece.decodeFrom
        val part = FloatArray(LATENT_SIZE * size)
        repeat(LATENT_SIZE) { c -> latent.copyInto(part, c * size, c * frames + piece.decodeFrom, c * frames + piece.decodeTo) }
        val wav = tensors(
            "z" to OnnxTensor.createTensor(environment, FloatBuffer.wrap(part), longArrayOf(1, LATENT_SIZE.toLong(), size.toLong()))
        ) { run(models.decoder, it, options) }
        check(wav.size == size * BASE_HOP)
        return VoiceAudio.resample(wav, BASE_SAMPLE_RATE, SAMPLE_RATE)
            .copyOfRange((piece.have - piece.decodeFrom) * HOP, (piece.convertTo - piece.decodeFrom) * HOP)
    }

    private fun convert(models: Synthesizer, audio: FloatArray, tone: FloatArray, options: OrtSession.RunOptions): FloatArray {
        val toneShape = longArrayOf(1, TONE_SIZE.toLong(), 1)
        return tensors(
            "wav" to OnnxTensor.createTensor(environment, FloatBuffer.wrap(audio), longArrayOf(1, audio.size.toLong())),
            "src" to OnnxTensor.createTensor(environment, FloatBuffer.wrap(models.sourceTone), toneShape),
            "tgt" to OnnxTensor.createTensor(environment, FloatBuffer.wrap(tone), toneShape),
            "tau" to scalar(TAU)
        ) { run(models.convert, it, options) }
    }

    private fun run(session: OrtSession, inputs: Map<String, OnnxTensor>, options: OrtSession.RunOptions): FloatArray =
        session.run(inputs, options).use { (it[0] as OnnxTensor).floatBuffer.toArray() }

    /** 들려주지 않고 짧게 돌려 첫 실행이 느린 것을 미리 겪고, 만드는 속도를 잰다. */
    private fun warmUp(models: Synthesizer) {
        OrtSession.RunOptions().use { options ->
            val speech = Speech(SystemClock.elapsedRealtime(), Long.MAX_VALUE / 2) { true }
            speak(models, WARM_UP_TEXT, models.sourceTone, options, speech)
            Log.i(TAG, "warmed up: ${speech.summary()}")
        }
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
        val opened = ArrayList<OrtSession>()
        return try {
            val symbols = context.assets.open("$DIR/symbols.txt").bufferedReader().useLines { lines ->
                lines.filter { it.isNotEmpty() }.associate { it.substringBefore('\t') to it.substringAfter('\t').toLong() }
            }
            val sourceTone = context.assets.open("$DIR/base_tone.bin").use { it.readBytes() }.toFloats()
            val text = KoreanSpeechText.load(context)
            listOf(FRONT, DECODER, CONVERT).forEach { opened += session(context, it) }
            Synthesizer(opened[0], opened[1], opened[2], text, symbols, sourceTone).also {
                val loadedMs = SystemClock.elapsedRealtime() - started
                warmUp(it)
                synthesizer = it
                Log.i(TAG, "loaded: ms=$loadedMs nativeHeapMb=${nativeHeapMb()}")
            }
        } catch (e: Throwable) {
            opened.forEach { it.close() }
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

    private fun nativeHeapMb() = Debug.getNativeHeapAllocatedSize() shr 20

    /** 앱을 켠 뒤 가장 많이 쓴 메모리. 받아쓰기와 통화가 쓴 것도 들어 있다. */
    private fun peakMb(): Long = runCatching {
        File("/proc/self/status").useLines { lines ->
            lines.first { it.startsWith("VmHWM") }.filter(Char::isDigit).toLong() / 1024
        }
    }.getOrDefault(-1)

    private const val MAX_PART = 60
    private const val KOREAN_TONE = 11L
    private const val WARM_UP_TEXT = "안녕하세요."

    // 이보다 오래 조용하면 상대방이 전화가 끊긴 줄 알 수 있어 기본 음성으로 읽는다.
    private const val START_LIMIT_MS = 10_000L
    private const val MAX_PAUSE_MS = 2_000L

    // 아직 만들지 않은 문장의 길이를 어림할 때 쓴다. 한 글자에 약 0.16초다.
    private const val FRAMES_PER_CHAR = 14
    private const val MAX_SLOW_IN_ROW = 2
    private const val REST_MS = 60_000L
    private const val ENROLL_TIMEOUT_MS = 30_000L
    private const val REQUIRED_FREE_BYTES = 900L * 1024 * 1024
}
