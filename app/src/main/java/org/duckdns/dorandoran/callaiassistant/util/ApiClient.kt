package org.duckdns.dorandoran.callaiassistant.util

import android.content.Context
import okhttp3.OkHttpClient
import org.duckdns.dorandoran.callaiassistant.auth.AuthApi
import org.duckdns.dorandoran.callaiassistant.auth.AuthInterceptor
import org.duckdns.dorandoran.callaiassistant.auth.AuthRepository
import org.duckdns.dorandoran.callaiassistant.auth.KeystoreTokenStore
import java.util.concurrent.Executors

/** 앱이 함께 쓰는 HTTP 클라이언트와 인증 상태. [init]은 [Application][android.app.Application]에서 한 번 부른다. */
object ApiClient {
    private lateinit var appContext: Context
    private val refreshExecutor = Executors.newSingleThreadExecutor()

    /** 토큰을 붙이지 않는 클라이언트. 백엔드가 아닌 서버(WhisperX 등)와 등록, 갱신에 쓴다. */
    val plain: OkHttpClient by lazy { OkHttpClient() }

    val auth: AuthRepository by lazy {
        AuthRepository(
            store = KeystoreTokenStore(appContext),
            api = AuthApi(plain, NetworkUrlUtil.DORANDORAN_HTTPS_BASE_URL)
        )
    }

    /** 백엔드 전용 클라이언트. 모든 요청과 WebSocket 핸드셰이크에 토큰을 붙인다. */
    val backend: OkHttpClient by lazy {
        plain.newBuilder()
            .addInterceptor(
                AuthInterceptor(
                    auth = auth,
                    backendUrls = listOf(
                        NetworkUrlUtil.DORANDORAN_HTTPS_BASE_URL,
                        NetworkUrlUtil.DORANDORAN_WSS_BASE_URL
                    ),
                    requestRefresh = ::refreshTokenIfNeeded
                )
            )
            .build()
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** 필요하면 백그라운드에서 토큰을 갱신한다. */
    fun refreshTokenIfNeeded() {
        refreshExecutor.execute { auth.refreshIfNeeded() }
    }
}
