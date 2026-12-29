package org.duckdns.dorandoran.callaiassistant.webrtc

import org.duckdns.dorandoran.callaiassistant.BuildConfig

/** ICE 서버 한 개의 접속 정보. 값이 비어 있는 서버는 목록에 넣지 않는다. */
data class IceServerConfig(
    val url: String,
    val username: String = "",
    val password: String = ""
) {
    companion object {
        fun fromBuildConfig(): List<IceServerConfig> = parse(
            stunUrl = BuildConfig.STUN_URL,
            turnUrls = BuildConfig.TURN_URLS,
            turnUsername = BuildConfig.TURN_USERNAME,
            turnPassword = BuildConfig.TURN_PASSWORD
        )

        fun parse(
            stunUrl: String,
            turnUrls: String,
            turnUsername: String,
            turnPassword: String
        ): List<IceServerConfig> = buildList {
            stunUrl.trim().takeIf { it.isNotEmpty() }?.let { add(IceServerConfig(it)) }
            if (turnUsername.isNotBlank() && turnPassword.isNotBlank()) {
                turnUrls.split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .forEach { add(IceServerConfig(it, turnUsername, turnPassword)) }
            }
        }
    }
}
