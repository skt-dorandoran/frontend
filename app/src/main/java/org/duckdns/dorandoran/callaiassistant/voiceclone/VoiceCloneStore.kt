package org.duckdns.dorandoran.callaiassistant.voiceclone

import android.content.Context
import android.util.AtomicFile
import org.duckdns.dorandoran.callaiassistant.voiceclone.OnDeviceVoice.toFloats
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 등록한 목소리의 음색 값을 앱 전용 저장소에 둔다. 백업 대상이 아닌 폴더를 쓴다. */
object VoiceCloneStore {
    private const val PREFS_NAME = "voice_clone_prefs"
    private const val FILE_NAME = "voice_tone.bin"

    // 음색 값을 저장하기 전 버전에서 쓰던 키. 이 값만 있으면 다시 녹음해야 한다.
    private const val KEY_OLD_VOICE_ID = "voice_id"
    private const val KEY_RETRAIN_REQUIRED = "retrain_required"

    fun hasVoice(context: Context): Boolean = file(context).isFile

    @Throws(IOException::class)
    fun save(context: Context, tone: FloatArray) {
        val bytes = ByteBuffer.allocate(tone.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { asFloatBuffer().put(tone) }.array()
        val target = AtomicFile(file(context))
        val stream = target.startWrite()
        try {
            stream.write(bytes)
            target.finishWrite(stream)
        } catch (e: IOException) {
            target.failWrite(stream)
            throw e
        }
        prefs(context).edit().clear().apply()
    }

    fun load(context: Context): FloatArray? = try {
        file(context).takeIf { it.isFile }?.readBytes()?.toFloats()?.takeIf { it.isNotEmpty() }
    } catch (_: IOException) {
        null
    }

    fun delete(context: Context): Boolean {
        prefs(context).edit().clear().apply()
        AtomicFile(file(context)).delete()
        return !hasVoice(context)
    }

    /** 이전 버전에서 목소리를 등록해 이 버전에서 다시 녹음해야 하면 true. */
    fun isRetrainRequired(context: Context): Boolean {
        val prefs = prefs(context)
        return !hasVoice(context) &&
            (!prefs.getString(KEY_OLD_VOICE_ID, null).isNullOrBlank() || prefs.getBoolean(KEY_RETRAIN_REQUIRED, false))
    }

    private fun file(context: Context) = File(context.noBackupFilesDir, FILE_NAME)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
