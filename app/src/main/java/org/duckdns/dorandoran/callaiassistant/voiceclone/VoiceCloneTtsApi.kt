package org.duckdns.dorandoran.callaiassistant.voiceclone

import android.content.Context
import android.media.AudioManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.duckdns.dorandoran.callaiassistant.auth.AiNotice
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import org.duckdns.dorandoran.callaiassistant.util.NetworkUrlUtil
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** 이 기기에서 만든 음성 모델이 아니어서 서버가 사용을 거부함 */
class VoiceNotOwnedException : IOException("Voice model is not owned by this device")

object VoiceCloneTtsApi {
    private const val TAG = "VoiceCloneTtsApi"

    /**
     * 음성 클론 TTS API 호출 및 WAV 파일 저장 후 경로 반환. 실패하면 null이며 호출한 쪽에서 내장 TTS로 대체한다.
     */
    suspend fun synthesizeVoiceClone(
        callId: String,
        text: String,
        voiceId: String,
        sourceType: String = "ai_response",
        context: Context
    ): File? = withContext(Dispatchers.IO) {
        // 통화 중 거부된 모델이면 다시 요청하지 않는다.
        if (VoiceCloneStore.getVoiceId(context) != voiceId) return@withContext null
        try {
            val json = JSONObject().apply {
                put("callId", callId)
                put("text", text)
                put("voiceId", voiceId)
                put("sourceType", sourceType)
            }
            val wavBytes = requestWav(json) ?: return@withContext null
            val file = File.createTempFile("voice_clone_tts_", ".wav", context.cacheDir)
            FileOutputStream(file).use { it.write(wavBytes) }
            file
        } catch (_: VoiceNotOwnedException) {
            VoiceCloneStore.requireRetrain(context, voiceId)
            ApiClient.auth.report(AiNotice.VOICE_RETRAIN_REQUIRED)
            null
        } catch (e: Exception) {
            Log.e(TAG, "VoiceClone TTS API 예외: ${e.javaClass.simpleName}")
            null
        }
    }

    internal fun requestWav(
        json: JSONObject,
        client: OkHttpClient = ApiClient.backend,
        baseUrl: String = NetworkUrlUtil.DORANDORAN_HTTPS_BASE_URL
    ): ByteArray? {
        val request = Request.Builder()
            .url("$baseUrl/api/v1/ai/synthesize-response")
            .post(json.toString().toRequestBody("application/json".toMediaTypeOrNull()))
            .build()
        return client.newCall(request).execute().use { response ->
            Log.d(TAG, "VoiceClone TTS API 응답: ${response.code}")
            if (response.code == 403) throw VoiceNotOwnedException()
            if (response.isSuccessful) response.body?.bytes() else null
        }
    }
}
