package org.duckdns.dorandoran.callaiassistant.auth

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

sealed interface AuthResult {
    class Success(val token: AuthToken) : AuthResult

    /** 접속 코드가 틀렸거나 토큰이 무효 또는 만료됨 */
    data object Unauthorized : AuthResult
    data class TooManyAttempts(val retryAfterSeconds: Long?) : AuthResult

    /** 연결 실패, 서버 오류, 알 수 없는 응답 */
    data object Unavailable : AuthResult
}

/** 접속 코드 등록과 토큰 갱신. 호출한 스레드에서 실행하므로 메인 스레드에서 부르지 않는다. */
class AuthApi(
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val now: () -> Long = System::currentTimeMillis
) {
    fun register(accessCode: String): AuthResult {
        val body = JSONObject().put("accessCode", accessCode).toString()
            .toRequestBody("application/json".toMediaType())
        return execute("/api/v1/auth/register") { post(body) }
    }

    fun refresh(token: AuthToken): AuthResult = execute("/api/v1/auth/refresh") {
        header("Authorization", "Bearer ${token.value}").post(ByteArray(0).toRequestBody())
    }

    private fun execute(path: String, configure: Request.Builder.() -> Request.Builder): AuthResult {
        if (baseUrl.isBlank()) return AuthResult.Unavailable
        return try {
            client.newCall(Request.Builder().url(baseUrl + path).configure().build()).execute().use(::parse)
        } catch (_: Exception) {
            AuthResult.Unavailable
        }
    }

    private fun parse(response: Response): AuthResult = when {
        response.code == 401 -> AuthResult.Unauthorized
        response.code == 429 ->
            AuthResult.TooManyAttempts(response.header("Retry-After")?.trim()?.toLongOrNull()?.takeIf { it > 0 })
        response.isSuccessful -> {
            val json = JSONObject(response.body?.string().orEmpty())
            val value = json.optString("accessToken")
            val expiresIn = json.optLong("expiresIn")
            if (value.isBlank() || expiresIn <= 0) {
                AuthResult.Unavailable
            } else {
                val issuedAt = now()
                AuthResult.Success(AuthToken(value, issuedAt, issuedAt + expiresIn * 1000))
            }
        }
        else -> AuthResult.Unavailable
    }
}
