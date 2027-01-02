package org.duckdns.dorandoran.callaiassistant.webrtc

import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 전화를 건 사람에게 상대방이 받을 때까지 연결음을 들려준다. 한국 연결음처럼 1초 울리고 2초 쉰다.
 * 서버는 상대방 휴대폰이 실제로 울리는지 알려 주지 않으므로, 서버가 통화를 접수한 때부터 울린다.
 */
class RingbackTone(private val scope: CoroutineScope, private val player: Player = CallTonePlayer()) {
    interface Player {
        /** [durationMs] 동안 한 번 울린다. */
        fun beep(durationMs: Int)

        /** 울리던 소리를 바로 멈춘다. */
        fun stop()
    }

    private var waiting = false
    private var job: Job? = null

    /** 새로 전화를 걸 때 부른다. 소리는 서버의 답을 받은 뒤에 난다. */
    @Synchronized
    fun prepare() {
        stop()
        waiting = true
    }

    /** 이 통화의 시그널링 메시지를 받을 때마다 부른다. [peers]는 joined에 담긴, 통화에 들어온 상대방 수다. */
    @Synchronized
    fun onSignal(type: String, peers: Int) {
        when (type) {
            "joined" -> if (peers > 0) stop() else start()
            "callee_joined", "answer", "rejected" -> stop()
        }
    }

    /** 연결됐거나, 끊었거나, 시간이 초과됐을 때. 다음 [prepare]까지 다시 울리지 않는다. */
    @Synchronized
    fun stop() {
        waiting = false
        job?.cancel() ?: return
        job = null
        player.stop()
        Log.d(TAG, "Ringback stopped")
    }

    private fun start() {
        if (!waiting || job != null) return
        Log.d(TAG, "Ringback started")
        job = scope.launch {
            while (true) {
                synchronized(this@RingbackTone) { if (isActive) player.beep(ON_MS) }
                delay(ON_MS + OFF_MS)
            }
        }
    }

    private companion object {
        const val TAG = "RingbackTone"
        const val ON_MS = 1_000
        const val OFF_MS = 2_000L
    }
}

/** 통화 음량을 따르고, 통화와 같은 곳(수화기, 스피커, 블루투스)에서 소리를 낸다. */
private class CallTonePlayer : RingbackTone.Player {
    private var generator: ToneGenerator? = null

    override fun beep(durationMs: Int) {
        try {
            val tone = generator ?: ToneGenerator(AudioManager.STREAM_VOICE_CALL, VOLUME).also { generator = it }
            // 미국 연결음도 한국과 같은 440Hz와 480Hz다. 울리는 길이만 줄여서 쓴다.
            if (!tone.startTone(ToneGenerator.TONE_CDMA_NETWORK_USA_RINGBACK, durationMs)) {
                Log.w("RingbackTone", "Tone did not start")
            }
        } catch (e: RuntimeException) {
            // 소리를 내지 못해도 통화는 계속한다.
            Log.w("RingbackTone", "Tone is unavailable: ${e.message}")
        }
    }

    override fun stop() {
        generator?.release()
        generator = null
    }

    private companion object {
        const val VOLUME = 80
    }
}
