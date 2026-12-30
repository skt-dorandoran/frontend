package org.duckdns.dorandoran.callaiassistant.webrtc

import android.os.SystemClock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 백엔드가 발급하는 STUN, TURN 서버와 단기 계정을 보관한다.
 * 받지 못했거나 만료됐으면 빌드 설정의 값([fallback])을 쓴다. 통화 연결을 막지 않도록 오류는 던지지 않는다.
 */
class IceServerRepository(
    client: OkHttpClient,
    private val baseUrl: String,
    private val fallback: List<IceServerConfig> = IceServerConfig.fromBuildConfig(),
    private val now: () -> Long = SystemClock::elapsedRealtime
) {
    private class Issued(val servers: List<IceServerConfig>, val refreshAtMs: Long, val expiresAtMs: Long)

    private val client = client.newBuilder().callTimeout(FETCH_TIMEOUT_MS, TimeUnit.MILLISECONDS).build()

    @Volatile
    private var issued: Issued? = null

    fun current(): List<IceServerConfig> =
        issued?.takeIf { now() < it.expiresAtMs && it.servers.isNotEmpty() }?.servers ?: fallback

    /** 남은 기간이 절반 이하면 새로 받는다. 최대 [FETCH_TIMEOUT_MS] 동안 기다리므로 메인 스레드에서 부르지 않는다. */
    @Synchronized
    fun refreshIfNeeded() {
        if (baseUrl.isBlank() || now() < (issued?.refreshAtMs ?: Long.MIN_VALUE)) return
        try {
            val request = Request.Builder().url("$baseUrl/api/v1/call/ice-servers").build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) issued = parse(response.body?.string().orEmpty())
            }
        } catch (_: Exception) {
            // 이미 받은 계정이나 빌드 설정의 값으로 통화를 시도한다.
        }
    }

    private fun parse(body: String): Issued {
        val json = JSONObject(body)
        val lifetimeMs = json.getLong("expiresIn") * 1000
        val list = json.getJSONArray("iceServers")
        val servers = (0 until list.length()).map(list::getJSONObject).flatMap { server ->
            val urls = server.getJSONArray("urls")
            (0 until urls.length()).map { i ->
                IceServerConfig(urls.getString(i), server.optString("username"), server.optString("credential"))
            }
        }
        val receivedAt = now()
        return Issued(servers, receivedAt + lifetimeMs / 2, receivedAt + lifetimeMs)
    }

    private companion object {
        const val FETCH_TIMEOUT_MS = 3_000L
    }
}
