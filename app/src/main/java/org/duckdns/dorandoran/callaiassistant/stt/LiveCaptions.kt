package org.duckdns.dorandoran.callaiassistant.stt

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * 통화 자막을 기기 안에서 만든다. 음성은 기기 밖으로 나가지 않고 파일로도 남기지 않는다.
 *
 * 모델은 한 번만 올려 내 말과 상대방 말이 나눠 쓰고, 스레드 하나에서 번갈아 처리한다.
 * 모델을 올리지 못하거나 인식이 밀려도 통화에는 영향을 주지 않고, 자막을 쓸 수 없다고 알리기만 한다.
 */
object LiveCaptions {
    interface Listener {
        fun onInterim(payload: RealtimeSttPayload)
        fun onFinal(payload: RealtimeSttPayload)

        /** [SILENCE_MS] 동안 말이 없을 때 한 번. */
        fun onSilence(durationSec: Double)

        /** 어느 한쪽이라도 자막을 쓸 수 없게 되거나(false) 양쪽 모두 다시 쓸 수 있을 때(true). */
        fun onAvailabilityChanged(available: Boolean)
    }

    private const val TAG = "LiveCaptions"
    private const val MODEL = "captions/ko.tzf"
    private const val VAD = "captions/silero_vad.onnx"
    const val SAMPLE_RATE = 16000
    private const val SILENCE_MS = 3_000L
    private const val POLL_MS = 100L
    private const val STEP_SAMPLES = SAMPLE_RATE / 5
    private const val MAX_BACKLOG = SAMPLE_RATE * 10
    private const val CAUGHT_UP = SAMPLE_RATE

    /** 밀려서 음성을 버린 뒤 이만큼 다시 밀리지 않아야 자막을 쓸 수 있다고 본다. */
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
    }.apply { removeOnCancelPolicy = true }

    // 아래는 worker에서만 읽고 쓴다.
    private val open = mutableSetOf<Stream>()
    private val blocked = mutableSetOf<Stream>()
    private var models = 0L

    /** 자막 한 줄기를 시작한다. 바로 돌아오고, 모델은 뒤에서 올린다. [Listener]는 자막 스레드에서 부른다. */
    fun start(context: Context, label: String, listener: Listener): Stream {
        val stream = Stream(label, listener)
        val app = context.applicationContext
        worker.execute { stream.open(app) }
        return stream
    }

    class Stream internal constructor(private val label: String, private val listener: Listener) {
        private val backlog = AudioBacklog(MAX_BACKLOG)

        @Volatile
        private var closed = false
        private var session = 0L
        private var captions = CaptionEvents()
        private var sessionStartSec = 0.0
        private var droppedAtMs: Long? = null
        private var silence: SilenceDetector? = null
        private var polling: ScheduledFuture<*>? = null
        private var nextSilenceCheckMs = 0L
        private var statsAtMs = 0L
        private var audioSamples = 0L
        private var busyMs = 0L
        private var maxBacklog = 0

        /** 16kHz 한 채널 음성을 넣는다. 통화 오디오 스레드에서 불러도 기다리지 않는다. */
        fun push(pcm: FloatArray) {
            if (!closed && pcm.isNotEmpty()) backlog.add(pcm)
        }

        fun stop() {
            closed = true
            worker.execute {
                close()
                blocked -= this
            }
        }

        internal fun open(context: Context) {
            if (closed) return
            try {
                session = TinyAsr.openSession(load(context))
            } catch (e: Throwable) {
                Log.w(TAG, "[$label] unavailable: ${e.javaClass.simpleName} ${e.message}")
                fail()
                return
            }
            open += this
            val now = SystemClock.elapsedRealtime()
            silence = SilenceDetector(SILENCE_MS, now)
            nextSilenceCheckMs = now + 1_000
            statsAtMs = now
            polling = worker.scheduleWithFixedDelay(::poll, POLL_MS, POLL_MS, TimeUnit.MILLISECONDS)
        }

        private fun poll() {
            if (closed) return
            try {
                step()
            } catch (e: Throwable) {
                Log.w(TAG, "[$label] stopped: ${e.javaClass.simpleName}")
                fail()
            }
        }

        /** 이 통화에서는 더 시도하지 않는다. */
        private fun fail() {
            setBlocked(true)
            closed = true
            close()
        }

        private fun step() {
            maxBacklog = maxOf(maxBacklog, backlog.size)
            if (backlog.consumeDropped()) {
                Log.w(TAG, "[$label] falling behind")
                setBlocked(true)
                droppedAtMs = SystemClock.elapsedRealtime()
                silence?.onText(SystemClock.elapsedRealtime())
                // 사이가 빠진 음성을 이어 붙이면 엉뚱한 말이 되므로 새로 시작한다.
                TinyAsr.closeSession(session)
                session = 0L
                session = TinyAsr.openSession(models)
                captions = CaptionEvents()
                sessionStartSec = audioSamples.toDouble() / SAMPLE_RATE
            }
            val pcm = backlog.take(STEP_SAMPLES.coerceAtLeast(backlog.size / 2))
            if (pcm.isNotEmpty()) {
                val started = SystemClock.elapsedRealtime()
                val events = TinyAsr.push(session, pcm, pcm.size)
                busyMs += SystemClock.elapsedRealtime() - started
                audioSamples += pcm.size
                if (events != null && !closed) {
                    captions.dispatch(String(events, Charsets.UTF_8), { heard(it, false) }, { heard(it, true) })
                }
            }
            if (droppedAtMs?.let { SystemClock.elapsedRealtime() - it >= RECOVERY_MS } == true && backlog.size < CAUGHT_UP) {
                droppedAtMs = null
                setBlocked(false)
            }
            checkSilence()
            logStats()
        }

        private fun heard(payload: RealtimeSttPayload, final: Boolean) {
            silence?.onText(SystemClock.elapsedRealtime())
            val shifted = payload.copy(start = payload.start?.plus(sessionStartSec))
            if (final) listener.onFinal(shifted) else listener.onInterim(shifted)
        }

        private fun checkSilence() {
            val now = SystemClock.elapsedRealtime()
            // 아직 인식하지 못한 음성이 있으면 말이 없는 것인지 알 수 없다.
            if (now < nextSilenceCheckMs || backlog.size > CAUGHT_UP) return
            nextSilenceCheckMs = now + 1_000
            silence?.check(now)?.let(listener::onSilence)
        }

        /** 속도와 메모리 확인용. 자막 글은 남기지 않는다. */
        private fun logStats() {
            val now = SystemClock.elapsedRealtime()
            if (now - statsAtMs < STATS_MS) return
            Log.i(
                TAG,
                "[$label] audioSec=${audioSamples / SAMPLE_RATE} busyMs=$busyMs maxBacklogMs=${maxBacklog * 1000L / SAMPLE_RATE} " +
                    "nativeHeapMb=${Debug.getNativeHeapAllocatedSize() shr 20}"
            )
            statsAtMs = now
            busyMs = 0
            maxBacklog = 0
        }

        private fun setBlocked(value: Boolean) {
            if (closed) return
            val before = blocked.isEmpty()
            if (value) blocked += this else blocked -= this
            if (before != blocked.isEmpty()) listener.onAvailabilityChanged(blocked.isEmpty())
        }

        private fun close() {
            polling?.cancel(false)
            polling = null
            if (session != 0L) TinyAsr.closeSession(session)
            session = 0L
            open -= this
            releaseIfUnused()
        }
    }

    private fun load(context: Context): Long {
        if (models != 0L) return models
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        // 네이티브 쪽은 메모리가 모자라면 예외 없이 앱을 끝내므로 먼저 확인한다.
        check(!memory.lowMemory && memory.availMem - memory.threshold >= MIN_FREE_BYTES) { "not enough memory" }
        val started = SystemClock.elapsedRealtime()
        models = TinyAsr.load(context.assets, MODEL, VAD)
        Log.i(TAG, "loaded: ms=${SystemClock.elapsedRealtime() - started} nativeHeapMb=${Debug.getNativeHeapAllocatedSize() shr 20}")
        return models
    }

    private fun releaseIfUnused() {
        if (open.isNotEmpty() || models == 0L) return
        TinyAsr.free(models)
        models = 0L
        Log.i(TAG, "released")
    }
}
