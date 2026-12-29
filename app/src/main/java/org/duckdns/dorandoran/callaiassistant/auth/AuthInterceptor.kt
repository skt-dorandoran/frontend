package org.duckdns.dorandoran.callaiassistant.auth

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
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
            response.isSuccessful -> auth.clearRateLimit()
        }
        if (auth.needsRefresh()) requestRefresh()
        return response
    }

    private fun isBackend(url: HttpUrl): Boolean =
        backends.any { it.scheme == url.scheme && it.host == url.host && it.port == url.port }
}
