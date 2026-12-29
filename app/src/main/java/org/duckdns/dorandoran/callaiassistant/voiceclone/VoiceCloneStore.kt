package org.duckdns.dorandoran.callaiassistant.voiceclone

import android.content.Context

object VoiceCloneStore {
    private const val PREFS_NAME = "voice_clone_prefs"
    private const val KEY_VOICE_ID = "voice_id"
    private const val KEY_RETRAIN_REQUIRED = "retrain_required"

    fun setVoiceId(context: Context, voiceId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_VOICE_ID, voiceId).remove(KEY_RETRAIN_REQUIRED).apply()
    }

    fun getVoiceId(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_VOICE_ID, null)?.takeIf { it.isNotBlank() }
    }

    fun clearVoiceId(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_VOICE_ID).remove(KEY_RETRAIN_REQUIRED).apply()
    }

    /** 서버가 거부한 모델을 더 쓰지 않도록 지우고 다시 학습이 필요하다고 표시한다. */
    fun requireRetrain(context: Context, rejectedVoiceId: String) {
        if (getVoiceId(context) != rejectedVoiceId) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_VOICE_ID).putBoolean(KEY_RETRAIN_REQUIRED, true).apply()
    }

    fun isRetrainRequired(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_RETRAIN_REQUIRED, false)
}
