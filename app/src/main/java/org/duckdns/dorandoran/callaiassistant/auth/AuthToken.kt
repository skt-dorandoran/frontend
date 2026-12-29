package org.duckdns.dorandoran.callaiassistant.auth

/** 백엔드 접근 토큰. 실수로 로그에 남지 않도록 toString에 값을 넣지 않는다. */
class AuthToken(
    val value: String,
    val issuedAtMs: Long,
    val expiresAtMs: Long
) {
    /** 남은 기간이 전체 유효 기간의 절반 이하인지 */
    fun needsRefresh(nowMs: Long): Boolean = expiresAtMs - nowMs <= (expiresAtMs - issuedAtMs) / 2

    override fun toString(): String = "AuthToken(expiresAtMs=$expiresAtMs)"
}

interface TokenStore {
    fun load(): AuthToken?
    fun save(token: AuthToken)
    fun clear()
}
