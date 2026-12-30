package org.duckdns.dorandoran.callaiassistant.voiceclone

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import org.duckdns.dorandoran.callaiassistant.util.NetworkUrlUtil
import org.json.JSONObject
import java.io.File

object VoiceCloneApi {
    private const val TAG = "VoiceCloneApi"

    enum class DeleteResult {
        DELETED,

        /** 다른 기기에서 만들었거나 소유자를 알 수 없는 모델 */
        NOT_OWNER,
        FAILED
    }

    /**
     * AI 음성 클론 모델 학습 요청
     * @return voiceId 등 (성공 시 JSONObject), 실패 시 null
     */
    fun trainVoiceClone(modelName: String, modelFile: File): JSONObject? {
        return try {
            val client = ApiClient.backend
            val requestBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("modelName", modelName)
                .addFormDataPart(
                    "modelFile",
                    modelFile.name,
                    modelFile.asRequestBody("audio/x-m4a".toMediaTypeOrNull())
                )
                .build()
            val request = Request.Builder()
                .url("${NetworkUrlUtil.DORANDORAN_HTTPS_BASE_URL}/api/v1/voice/clone")
                .post(requestBody)
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    android.util.Log.d(TAG, "trainVoiceClone 성공")
                    JSONObject(response.body?.string().orEmpty())
                } else {
                    android.util.Log.e(TAG, "trainVoiceClone 실패: status=${response.code}")
                    null
                }
            }
        } catch (e: Exception) {
            android.util.Log.e(TAG, "trainVoiceClone 예외: ${e.javaClass.simpleName}")
            null
        }
    }

    /**
     * AI 음성 클론 모델 삭제
     */
    fun deleteVoiceClone(
        voiceId: String,
        client: OkHttpClient = ApiClient.backend,
        baseUrl: String = NetworkUrlUtil.DORANDORAN_HTTPS_BASE_URL
    ): DeleteResult {
        return try {
            val json = JSONObject()
            json.put("voiceId", voiceId)
            val body = json.toString().toRequestBody("application/json".toMediaTypeOrNull())
            val request = Request.Builder()
                .url("$baseUrl/api/v1/voice/$voiceId")
                .delete(body)
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val result = JSONObject(response.body?.string().orEmpty()).optString("status") == "ok"
                    android.util.Log.d(TAG, "deleteVoiceClone 응답: ok=$result")
                    if (result) DeleteResult.DELETED else DeleteResult.FAILED
                } else {
                    android.util.Log.e(TAG, "deleteVoiceClone 실패: status=${response.code}")
                    if (response.code == 403) DeleteResult.NOT_OWNER else DeleteResult.FAILED
                }
            }
        } catch (e: Exception) {
            android.util.Log.e(TAG, "deleteVoiceClone 예외: ${e.javaClass.simpleName}")
            DeleteResult.FAILED
        }
    }
}
