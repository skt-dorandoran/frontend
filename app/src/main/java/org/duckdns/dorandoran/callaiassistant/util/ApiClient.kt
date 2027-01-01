package org.duckdns.dorandoran.callaiassistant.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import okhttp3.OkHttpClient
import org.duckdns.dorandoran.callaiassistant.auth.AuthApi
import org.duckdns.dorandoran.callaiassistant.auth.AuthInterceptor
import org.duckdns.dorandoran.callaiassistant.auth.AuthRepository
import org.duckdns.dorandoran.callaiassistant.auth.KeystoreTokenStore
import org.duckdns.dorandoran.callaiassistant.auth.TokenKeeper
import org.duckdns.dorandoran.callaiassistant.webrtc.IceServerRepository
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 앱이 함께 쓰는 HTTP 클라이언트와 인증 상태. [init]은 [Application][android.app.Application]에서 한 번 부른다. */
object ApiClient {
    private lateinit var appContext: Context
    private val tokenKeeper by lazy { TokenKeeper(auth, Executors.newSingleThreadScheduledExecutor()) }

    /** 토큰을 붙이지 않는 클라이언트. 백엔드가 아닌 서버(WhisperX 등)와 등록, 갱신에 쓴다. */
    val plain: OkHttpClient by lazy { OkHttpClient() }

    /** 등록을 기다리는 통화와 AI 요청이 오래 막히지 않게 시간을 제한한다. */
    private val registration by lazy { plain.newBuilder().callTimeout(10, TimeUnit.SECONDS).build() }

    val auth: AuthRepository by lazy {
        AuthRepository(
            store = KeystoreTokenStore(appContext),
            api = AuthApi(registration, NetworkUrlUtil.DORANDORAN_HTTPS_BASE_URL)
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
                        NetworkUrlUtil.SIGNALING_URL
                    ),
                    requestToken = { tokenKeeper.check() }
                )
            )
            .build()
    }

    /** 통화 시그널링 전용. 네트워크가 바뀌어 조용히 끊긴 연결을 찾아 다시 연결할 수 있게 한다. */
    val signaling: OkHttpClient by lazy {
        backend.newBuilder().pingInterval(30, TimeUnit.SECONDS).build()
    }

    /** 발신 통화 전용. 상대가 받았다는 신호를 놓치지 않도록 조용히 끊긴 연결을 더 빨리 찾는다. */
    val callSignaling: OkHttpClient by lazy {
        signaling.newBuilder().pingInterval(10, TimeUnit.SECONDS).build()
    }

    val iceServers: IceServerRepository by lazy {
        IceServerRepository(backend, NetworkUrlUtil.DORANDORAN_HTTPS_BASE_URL)
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** 앱이 켜질 때 부른다. 백그라운드에서 토큰을 준비하고, 네트워크에 연결될 때마다 다시 확인한다. */
    fun keepToken() {
        tokenKeeper.check()
        try {
            appContext.getSystemService(ConnectivityManager::class.java)
                .registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = tokenKeeper.retryNow()
                })
        } catch (e: RuntimeException) {
            Log.w("ApiClient", "Network callback is unavailable: ${e.javaClass.simpleName}")
        }
    }

    /** 사용자가 앱을 열거나 전화를 걸 때 부른다. 등록하지 못한 상태면 기다리지 않고 다시 시도한다. */
    fun retryTokenNow() = tokenKeeper.retryNow()
}
