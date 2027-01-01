package org.duckdns.dorandoran.callaiassistant.voiceclone

import android.content.Context
import android.media.AudioManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.duckdns.dorandoran.callaiassistant.SettingsStore
import org.duckdns.dorandoran.callaiassistant.auth.AiNotice
import org.duckdns.dorandoran.callaiassistant.tts.SherpaOnnxTtsManager
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import java.util.concurrent.atomic.AtomicBoolean

/** 등록한 목소리로 글을 읽는다. */
object VoiceCloneTts {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val playing = Mutex()

    /** 음성 클론을 켜 두었고 등록한 목소리가 있으면 true. */
    fun isReady(context: Context): Boolean =
        SettingsStore.isVoiceCloneEnabled(context) && OnDeviceVoice.isSupported && VoiceCloneStore.hasVoice(context)

    /** 통화가 시작될 때 부르면 첫 문장이 빨리 나온다. */
    fun prepare(context: Context) {
        if (isReady(context)) {
            OnDeviceVoice.prepare(context)
        } else if (SettingsStore.isVoiceCloneEnabled(context) && VoiceCloneStore.isRetrainRequired(context)) {
            ApiClient.auth.report(AiNotice.VOICE_RETRAIN_REQUIRED)
        }
    }

    /**
     * [text]를 등록한 목소리로 만드는 대로 들려주고, 다 들려준 뒤 돌아온다. 상대방에게도 보낸다.
     * 읽지 못한 글을 돌려주므로 부른 쪽에서 기본 목소리로 읽는다. 다 읽었으면 null이다.
     * 소리가 나기 직전에 [onStart]를 부르며, false면 들려주지 않고 글을 그대로 돌려준다.
     */
    suspend fun speak(
        context: Context,
        text: String,
        audioManager: AudioManager,
        onStart: () -> Boolean = { true }
    ): String? {
        if (!isReady(context)) return text
        val started = AtomicBoolean()
        // 읽는 도중에 화면을 옮겨도 문장이 끊기지 않게 한다. 통화가 끝나면 재생이 멈추고 만들기도 멈춘다.
        val speaking = scope.async {
            speakNow(context, text, audioManager) { onStart().also { if (it) started.set(true) } }
        }
        try {
            return speaking.await()
        } catch (e: CancellationException) {
            if (!started.get()) speaking.cancel()
            throw e
        }
    }

    private suspend fun speakNow(context: Context, text: String, audioManager: AudioManager, onStart: () -> Boolean): String? {
        val tone = withContext(Dispatchers.IO) { VoiceCloneStore.load(context) } ?: return text
        return coroutineScope {
            val pieces = Channel<FloatArray>(Channel.UNLIMITED)
            var allowed = true
            val player = launch {
                val first = pieces.receiveCatching().getOrNull() ?: return@launch
                // 앞서 읽던 글이 있으면 끝난 뒤에 들려준다.
                playing.withLock {
                    allowed = withContext(Dispatchers.Main) { onStart() }
                    if (allowed) SherpaOnnxTtsManager.playStream(first, pieces, OnDeviceVoice.SAMPLE_RATE, audioManager)
                }
                pieces.cancel()
            }
            val rest = try {
                OnDeviceVoice.speak(context, text, tone) { pieces.trySend(it).isSuccess }
            } finally {
                pieces.close()
            }
            player.join()
            if (allowed) rest else text
        }
    }
}
