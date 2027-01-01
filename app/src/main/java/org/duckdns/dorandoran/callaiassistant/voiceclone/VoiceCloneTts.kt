package org.duckdns.dorandoran.callaiassistant.voiceclone

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.duckdns.dorandoran.callaiassistant.SettingsStore
import org.duckdns.dorandoran.callaiassistant.auth.AiNotice
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import java.io.File
import java.io.IOException

/** 등록한 목소리로 글을 읽은 WAV 파일을 만든다. */
object VoiceCloneTts {
    private const val TAG = "VoiceCloneTts"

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

    /** 실패하거나 너무 오래 걸리면 null이며, 부른 쪽에서 기본 목소리로 읽는다. 파일은 재생한 쪽에서 지운다. */
    suspend fun synthesize(context: Context, text: String): File? = withContext(Dispatchers.IO) {
        if (!isReady(context)) return@withContext null
        val tone = VoiceCloneStore.load(context) ?: return@withContext null
        val audio = OnDeviceVoice.synthesize(context, text, tone) ?: return@withContext null
        try {
            File.createTempFile("voice_clone_tts_", ".wav", context.cacheDir)
                .also { VoiceAudio.writeWav(it, audio, OnDeviceVoice.SAMPLE_RATE) }
        } catch (e: IOException) {
            Log.w(TAG, "wav write failed: ${e.javaClass.simpleName}")
            null
        }
    }
}
