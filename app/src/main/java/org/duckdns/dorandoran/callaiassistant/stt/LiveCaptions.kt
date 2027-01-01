package org.duckdns.dorandoran.callaiassistant.stt

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * 통화 자막을 기기 안에서 만든다. 음성은 기기 밖으로 나가지 않고 파일로도 남기지 않는다. 로그에는 자막 글을 쓰지 않는다.
 *
 * 모델은 한 번만 올려 내 말과 상대방 말이 나눠 쓴다. 스레드 하나에서 처리하고, 함께 밀리면 상대방 말을 먼저 받아쓴다.
 * 모델을 올리지 못하거나 인식이 밀려도 통화에는 영향을 주지 않고 [Listener.onStateChanged]로 알리기만 한다.
 */
object LiveCaptions {
    interface Listener {
        fun onInterim(payload: RealtimeSttPayload)
        fun onFinal(payload: RealtimeSttPayload)

        /** [SILENCE_MS] 동안 말이 없을 때 한 번. */
        fun onSilence(durationSec: Double)

        /** 양쪽 자막 가운데 더 나쁜 쪽의 상태가 바뀔 때. */
        fun onStateChanged(state: State)
    }

    enum class State { WORKING, SKIPPED, UNAVAILABLE }

    /** 앞에 적은 쪽을 먼저 받아쓴다. 자막이 꼭 필요한 것은 상대방의 말이다. */
    enum class Speaker(internal val maxBacklog: Int) { REMOTE(SAMPLE_RATE * 15), LOCAL(SAMPLE_RATE * 10) }

    private const val TAG = "LiveCaptions"
    private const val MODEL = "captions/ko.tzf"
    private const val VAD = "captions/silero_vad.onnx"
    const val SAMPLE_RATE = 16000
    private const val SILENCE_MS = 3_000L
    private const val POLL_MS = 50L
    private const val MIN_STEP = SAMPLE_RATE / 10
    private const val STEP_SAMPLES = SAMPLE_RATE / 5
    private const val CAUGHT_UP = SAMPLE_RATE

    /** 음성을 버린 뒤 이만큼 다시 버리지 않아야 자막이 제대로 나온다고 본다. */
    private const val RECOVERY_MS = 15_000L
    private const val MIN_FREE_BYTES = 250L shl 20
    private const val STATS_MS = 60_000L

    // 통화 오디오와 화면보다 뒤, AI 보정 받아쓰기(4)보다는 앞이다.
    private const val THREAD_PRIORITY = 1

    private val worker = ScheduledThreadPoolExecutor(1) { task ->
        Thread({
            Process.setThreadPriority(THREAD_PRIORITY)
            task.run()
        }, "live-captions")
    }

    // 아래는 worker에서만 읽고 쓴다.
    private val open = mutableListOf<Stream>()
    private val troubled = mutableMapOf<Stream, State>()
    private var models = 0L
    private var pumping = false

    /** 자막 한 줄기를 시작한다. 바로 돌아오고, 모델은 뒤에서 올린다. [Listener]는 자막 스레드에서 부른다. */
    fun start(context: Context, speaker: Speaker, listener: Listener): Stream {
        val stream = Stream(speaker, listener)
        val app = context.applicationContext
        worker.execute { stream.open(app) }
        return stream
    }

    /** 가장 급한 음성을 한 토막 처리하고 다시 줄을 선다. 그 사이에 [Stream.stop] 같은 다른 일이 끼어들 수 있다. */
    private fun pump() {
        open.toList().forEach { it.guarded(it::tick) }
        val next = open.filter { it.ready }.minByOrNull { it.speaker }
        next?.let { it.guarded(it::step) }
        pumping = open.isNotEmpty()
        if (pumping) worker.schedule(::pump, if (next == null) POLL_MS else 0L, TimeUnit.MILLISECONDS)
    }

    class Stream internal constructor(internal val speaker: Speaker, private val listener: Listener) {
        private val label = speaker.name.lowercase()
        private val backlog = AudioBacklog(speaker.maxBacklog)

        @Volatile
        private var closed = false
        private var session = 0L
        private var captions = CaptionEvents()
        private var sessionStartSec = -TinyAsr.LEAD_SEC
        private var skippedAtMs: Long? = null
        private var silence: SilenceDetector? = null
        private var nextSilenceCheckMs = 0L
        private var sentenceOpen = false

        private var statsAtMs = 0L
        private var audioSamples = 0L
        private var busyMs = 0L
        private var maxBacklog = 0
        private var skippedSamples = 0L

        internal val ready get() = backlog.size >= MIN_STEP

        /** 16kHz 한 채널 음성을 넣는다. 통화 오디오 스레드에서 불러도 기다리지 않는다. */
        fun push(pcm: FloatArray) {
            if (!closed && pcm.isNotEmpty()) backlog.add(pcm)
        }

        fun stop() {
            closed = true
            worker.execute {
                close()
                troubled -= this
            }
        }

        internal fun open(context: Context) = guarded {
            session = TinyAsr.openSession(load(context))
            open += this
            val now = SystemClock.elapsedRealtime()
            silence = SilenceDetector(SILENCE_MS, now)
            nextSilenceCheckMs = now + 1_000
            statsAtMs = now
            if (!pumping) {
                pumping = true
                worker.execute(::pump)
            }
        }

        /** 실패하면 이 통화에서는 더 시도하지 않는다. */
        internal fun guarded(block: () -> Unit) {
            if (closed) return
            try {
                block()
            } catch (e: Throwable) {
                Log.w(TAG, "[$label] stopped: ${e.javaClass.simpleName} ${e.message}")
                setState(State.UNAVAILABLE)
                closed = true
                close()
            }
        }

        /** 처리할 음성이 없어도 하는 일. */
        internal fun tick() {
            val now = SystemClock.elapsedRealtime()
            maxBacklog = maxOf(maxBacklog, backlog.size)
            val dropped = backlog.consumeDropped()
            if (dropped > 0) restart(dropped, now)
            if (skippedAtMs?.let { now - it >= RECOVERY_MS } == true && backlog.size < CAUGHT_UP) {
                skippedAtMs = null
                setState(State.WORKING)
            }
            // 아직 인식하지 못한 음성이 있으면 말이 없는 것인지 알 수 없다.
            if (now >= nextSilenceCheckMs && backlog.size <= CAUGHT_UP) {
                nextSilenceCheckMs = now + 1_000
                silence?.check(now)?.let {
                    Log.d(TAG, "[$label] silence: sec=$it")
                    listener.onSilence(it)
                }
            }
            if (now - statsAtMs >= STATS_MS) logStats(now)
        }

        internal fun step() {
            // 밀렸을 때는 크게 떼어 한꺼번에 따라잡는다.
            val pcm = backlog.take(STEP_SAMPLES.coerceAtLeast(backlog.size / 2))
            val started = SystemClock.elapsedRealtime()
            val events = TinyAsr.push(session, pcm, pcm.size)
            busyMs += SystemClock.elapsedRealtime() - started
            audioSamples += pcm.size
            dispatch(events)
        }

        /** 사이가 빠진 음성을 이어 붙이면 엉뚱한 말이 되므로, 들은 데까지 확정하고 새로 시작한다. */
        private fun restart(dropped: Int, now: Long) {
            Log.w(TAG, "[$label] skipped: sec=${dropped.toDouble() / SAMPLE_RATE}")
            skippedSamples += dropped
            skippedAtMs = now
            setState(State.SKIPPED)
            dispatch(TinyAsr.finish(session))
            silence?.onText(now)
            audioSamples += dropped
            TinyAsr.closeSession(session)
            session = 0L
            session = TinyAsr.openSession(models)
            captions = CaptionEvents()
            sentenceOpen = false
            sessionStartSec = audioSamples.toDouble() / SAMPLE_RATE - TinyAsr.LEAD_SEC
        }

        private fun dispatch(events: ByteArray?) {
            if (events == null || closed) return
            captions.dispatch(String(events, Charsets.UTF_8), { heard(it, false) }, { heard(it, true) })
        }

        private fun heard(payload: RealtimeSttPayload, final: Boolean) {
            silence?.onText(SystemClock.elapsedRealtime())
            val shifted = payload.copy(
                start = payload.start?.plus(sessionStartSec),
                end = payload.end?.plus(sessionStartSec)
            )
            if (final || !sentenceOpen) {
                // 마지막 낱말을 말한 뒤 글이 나올 때까지 걸린 시간. 아직 처리하지 못한 음성도 그만큼 늦은 것이다.
                val now = (audioSamples + backlog.size).toDouble() / SAMPLE_RATE
                val delayMs = shifted.end?.let { ((now - it) * 1000).toLong() }
                Log.d(TAG, "[$label] ${if (final) "sentence" else "first"}: startSec=${shifted.start} delayMs=$delayMs backlogMs=${ms(backlog.size)}")
            }
            sentenceOpen = !final
            if (final) listener.onFinal(shifted) else listener.onInterim(shifted)
        }

        private fun logStats(now: Long) {
            Log.i(
                TAG,
                "[$label] audioSec=${audioSamples / SAMPLE_RATE} busyMs=$busyMs maxBacklogMs=${ms(maxBacklog)} " +
                    "skippedSec=${skippedSamples / SAMPLE_RATE} pssMb=${Debug.getPss() shr 10}"
            )
            statsAtMs = now
            busyMs = 0
            maxBacklog = 0
        }

        private fun ms(samples: Int) = samples * 1000L / SAMPLE_RATE

        private fun setState(state: State) {
            val before = worst()
            if (state == State.WORKING) troubled -= this else troubled[this] = state
            if (worst() != before) listener.onStateChanged(worst())
        }

        private fun close() {
            if (session != 0L) TinyAsr.closeSession(session)
            session = 0L
            open -= this
            releaseIfUnused()
        }
    }

    private fun worst() = troubled.values.maxOrNull() ?: State.WORKING

    private fun load(context: Context): Long {
        if (models != 0L) return models
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        // 네이티브 쪽은 메모리가 모자라면 예외 없이 앱을 끝내므로 먼저 확인한다.
        check(!memory.lowMemory && memory.availMem - memory.threshold >= MIN_FREE_BYTES) { "not enough memory" }
        val started = SystemClock.elapsedRealtime()
        models = TinyAsr.load(context.assets, MODEL, VAD)
        Log.i(TAG, "loaded: ms=${SystemClock.elapsedRealtime() - started} pssMb=${Debug.getPss() shr 10}")
        return models
    }

    private fun releaseIfUnused() {
        if (open.isNotEmpty() || models == 0L) return
        TinyAsr.free(models)
        models = 0L
        Log.i(TAG, "released")
    }
}
