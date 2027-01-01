package org.duckdns.dorandoran.callaiassistant.auth

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException

/** 토큰이 없어 요청을 보내지 않았음을 나타낸다. */
class AuthRequiredException : IOException("Access code is not registered")

/**
 * 백엔드 요청(HTTP, WebSocket)에 토큰을 붙이고 인증 관련 응답을 [AuthRepository]에 알린다.
 * 토큰은 [backendUrls]와 스킴, 호스트, 포트가 모두 같은 주소에만 보낸다. 다른 호스트로 리다이렉트되면
 * OkHttp가 Authorization 헤더를 뺀다.
 */
class AuthInterceptor(
    private val auth: AuthRepository,
    backendUrls: List<String>,
    private val requestRefresh: () -> Unit
) : Interceptor {
    private val backends = backendUrls.mapNotNull { url ->
        // HttpUrl은 ws 주소를 다루지 않으므로 OkHttp와 같은 방식으로 바꾼다.
        when {
            url.startsWith("wss:", ignoreCase = true) -> "https:" + url.substring(4)
            url.startsWith("ws:", ignoreCase = true) -> "http:" + url.substring(3)
            else -> url
        }.toHttpUrlOrNull()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!isBackend(request.url)) return chain.proceed(request)
        val token = auth.currentToken() ?: throw AuthRequiredException()

        val response = chain.proceed(
            request.newBuilder().header("Authorization", "Bearer ${token.value}").build()
        )
        // 리다이렉트된 다른 서버의 응답으로 토큰을 지우지 않는다.
        if (!isBackend(response.request.url)) return response
        when {
            response.code == 401 -> auth.onTokenRejected(token)
            response.code == 429 -> auth.report(AiNotice.RATE_LIMITED)
            response.code == 503 && isAiText(request.url) -> auth.report(aiNotice(response))
            response.isSuccessful -> {
                auth.clearRateLimit()
                if (isAiText(request.url)) auth.onAiTextSucceeded()
            }
        }
        if (auth.needsRefresh()) requestRefresh()
        return response
    }

    private fun isAiText(url: HttpUrl): Boolean = url.encodedPath in AI_TEXT_PATHS

    /** 본문은 요청한 쪽도 읽으므로 복사해서 본다. 서버 앞의 프록시가 준 503에는 code가 없다. */
    private fun aiNotice(response: Response): AiNotice {
        val code = runCatching { JSONObject(response.peekBody(MAX_ERROR_BYTES).string()).optString("code") }.getOrNull()
        return if (code == "ai_quota_exceeded") AiNotice.AI_QUOTA_EXCEEDED else AiNotice.AI_UNAVAILABLE
    }

    private fun isBackend(url: HttpUrl): Boolean =
        backends.any { it.scheme == url.scheme && it.host == url.host && it.port == url.port }

    private companion object {
        val AI_TEXT_PATHS = setOf("/api/v1/ai/generate-response", "/api/v1/ai/correct-speech")
        const val MAX_ERROR_BYTES = 4096L
    }
}
