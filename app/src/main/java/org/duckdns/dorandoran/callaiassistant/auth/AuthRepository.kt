package org.duckdns.dorandoran.callaiassistant.auth

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 통화 중 소리나 AI 기능(자막, 추천 답변, 보정, 음성 클론)을 쓸 수 없는 이유 */
enum class AiNotice(val message: String, val blocksCaptions: Boolean) {
    /** 통화 연결이 끊겨 다시 잇는 중. 다른 안내보다 먼저 보여 준다. */
    RECONNECTING("다시 연결하고 있어요. 지금은 소리가 전달되지 않아요.", true),
    CAPTION_UNAVAILABLE("지금은 이 기기에서 자막을 쓸 수 없어요. 통화는 계속됩니다.", true),
    CAPTION_SKIPPED("자막이 밀려 일부가 빠졌어요. 통화는 계속됩니다.", true),
    RATE_LIMITED("AI 기능을 너무 많이 사용했어요. 잠시 후 다시 시도해 주세요.", false),

    /** 서버가 쓰는 외부 AI의 사용량이 떨어짐. 보정과 추천 답변에만 해당한다. */
    AI_QUOTA_EXCEEDED("AI 사용량을 다 써서 보정과 새 추천 답변을 쓸 수 없어요. 통화와 자막은 계속됩니다.", false),
    AI_UNAVAILABLE("지금은 AI 보정과 새 추천 답변을 쓸 수 없어요. 통화와 자막은 계속됩니다.", false),
    VOICE_RETRAIN_REQUIRED(
        "기본 목소리로 전달하고 있어요. 내 목소리를 쓰려면 설정 > 음성 클론에서 목소리를 다시 녹음해 주세요.",
        false
    )
}

/**
 * 토큰과 통화 중 안내를 관리한다. 여러 스레드에서 함께 쓴다.
 * 토큰이 없으면 사용자에게 묻지 않고 기기를 등록해 받는다. [elapsed]는 기기 시계를 바꿔도 달라지지 않는 시각이다.
 */
class AuthRepository(
    private val store: TokenStore,
    private val api: AuthApi,
    private val now: () -> Long = System::currentTimeMillis,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime
) {
    private val stateLock = Any()
    private val requestLock = Any()
    private var token: AuthToken? = store.load()
    @Volatile
    private var nextRefreshAtMs = 0L

    /** 마지막으로 서버가 토큰을 받아 준 뒤 등록한 횟수. 등록은 되는데 토큰이 계속 거부될 때도 간격을 늘린다. */
    private var registerAttempts = 0
    private var lastRegisterAtMs = 0L
    private var nextRegisterAtMs = Long.MIN_VALUE

    /** 서버가 Retry-After로 정한 시각. 네트워크가 바뀌어도 이때까지는 등록하지 않는다. */
    private var registerBlockedUntilMs = Long.MIN_VALUE

    private val _registered = MutableStateFlow(token != null)

    /** 토큰이 있어 서버에 연결할 수 있는지 */
    val registered: StateFlow<Boolean> = _registered.asStateFlow()

    private val _notice = MutableStateFlow<AiNotice?>(null)

    /** 사용자에게 보여 줄 안내. 문제가 없으면 null. */
    val notice: StateFlow<AiNotice?> = _notice.asStateFlow()

    /** 저장된 토큰. 기기 시계가 틀릴 수 있으므로 만료 여부는 서버의 401 응답으로 판단한다. */
    fun currentToken(): AuthToken? = synchronized(stateLock) { token }

    /**
     * 토큰을 돌려준다. 없으면 기기를 등록해 받는다. 동시에 불러도 등록은 한 번만 한다.
     * 등록하지 못했거나 아직 다시 시도할 때가 아니면 null이다. 메인 스레드에서 부르지 않는다.
     */
    fun ensureToken(): AuthToken? = currentToken() ?: synchronized(requestLock) {
        currentToken() ?: if (registerDelayMs() == 0L) register() else null
    }

    private fun register(): AuthToken? {
        synchronized(stateLock) {
            registerAttempts++
            val delay = REGISTER_RETRY_MS shl (registerAttempts - 1)
            lastRegisterAtMs = elapsed()
            nextRegisterAtMs = lastRegisterAtMs + delay.coerceAtMost(REGISTER_RETRY_MAX_MS)
        }
        when (val result = api.register()) {
            is AuthResult.Success -> accept(result.token)
            is AuthResult.TooManyAttempts -> result.retryAfterSeconds?.let {
                synchronized(stateLock) {
                    registerBlockedUntilMs = elapsed() + it.coerceAtMost(MAX_RETRY_AFTER_SECONDS) * 1000
                }
            }
            else -> Unit
        }
        return currentToken()
    }

    /** 다음 등록까지 남은 시간. 여러 번 실패해 멈췄으면 null이며, [allowRegister]를 부르면 이어서 등록한다. */
    fun registerDelayMs(): Long? = synchronized(stateLock) {
        if (registerAttempts >= MAX_REGISTER_ATTEMPTS) return@synchronized null
        val at = maxOf(nextRegisterAtMs, registerBlockedUntilMs)
        if (elapsed() >= at) 0L else at - elapsed()
    }

    /**
     * 네트워크에 다시 연결됐거나 사용자가 앱을 쓰기 시작하면 늘어난 간격을 기다리지 않고 등록하게 한다.
     * 한꺼번에 여러 번 불릴 수 있으므로 마지막 등록에서 가장 짧은 간격은 지킨다.
     */
    fun allowRegister() = synchronized(stateLock) {
        if (registerAttempts == 0) return@synchronized
        registerAttempts = 1
        nextRegisterAtMs = lastRegisterAtMs + REGISTER_RETRY_MS
    }

    /** 서버가 [accepted]를 받아 주었다. */
    fun onTokenAccepted(accepted: AuthToken) = synchronized(stateLock) {
        if (token !== accepted) return@synchronized
        registerAttempts = 0
        nextRegisterAtMs = Long.MIN_VALUE
    }

    fun needsRefresh(): Boolean =
        now() >= nextRefreshAtMs && synchronized(stateLock) { token?.needsRefresh(now()) == true }

    /** 남은 기간이 절반 이하면 갱신한다. 동시에 불러도 요청은 한 번만 보낸다. */
    fun refreshIfNeeded() = synchronized(requestLock) {
        // 먼저 들어온 스레드가 갱신했거나 방금 실패했으면 여기서 끝난다.
        if (!needsRefresh()) return@synchronized
        currentToken()?.let(::refresh)
    }

    private fun refresh(current: AuthToken): AuthResult {
        val result = api.refresh(current)
        when (result) {
            is AuthResult.Success -> synchronized(stateLock) {
                // 갱신하는 동안 다시 등록했으면 새로 받은 토큰을 그대로 둔다.
                if (token === current) accept(result.token)
            }
            AuthResult.Unauthorized -> onTokenRejected(current)
            is AuthResult.TooManyAttempts ->
                nextRefreshAtMs = now() + (result.retryAfterSeconds?.times(1000) ?: REFRESH_RETRY_MS)
            AuthResult.Unavailable -> nextRefreshAtMs = now() + REFRESH_RETRY_MS
        }
        return result
    }

    /** 서버가 401로 거부한 토큰을 지운다. 그사이 새 토큰을 받았으면 아무것도 하지 않는다. */
    fun onTokenRejected(rejected: AuthToken) = synchronized(stateLock) {
        if (token !== rejected) return@synchronized
        token = null
        store.clear()
        _registered.value = false
    }

    /** 끝난 통화의 안내가 다음 통화에 남지 않게 지운다. */
    fun onCallEnded() = synchronized(stateLock) { _notice.value = null }

    /** 통화 중 알게 된 문제를 알린다. 자막을 막는 안내가 있으면 덮어쓰지 않는다. */
    fun report(notice: AiNotice) = synchronized(stateLock) {
        if (_notice.value?.blocksCaptions == true && !notice.blocksCaptions) return@synchronized
        _notice.value = notice
    }

    /** 자막을 다시 쓸 수 있으면 안내를 지운다. */
    fun onCaptionsRecovered() = synchronized(stateLock) {
        if (_notice.value == AiNotice.CAPTION_UNAVAILABLE || _notice.value == AiNotice.CAPTION_SKIPPED) _notice.value = null
    }

    fun clearRateLimit() = synchronized(stateLock) {
        if (_notice.value == AiNotice.RATE_LIMITED) _notice.value = null
    }

    /** 보정이나 추천 답변이 다시 되면 안내를 지운다. */
    fun onAiTextSucceeded() = synchronized(stateLock) {
        if (_notice.value == AiNotice.AI_QUOTA_EXCEEDED || _notice.value == AiNotice.AI_UNAVAILABLE) _notice.value = null
    }

    private fun accept(newToken: AuthToken) = synchronized(stateLock) {
        token = newToken
        store.save(newToken)
        nextRefreshAtMs = 0L
        _registered.value = true
    }

    private companion object {
        const val REFRESH_RETRY_MS = 10 * 60 * 1000L

        // 5초부터 두 배씩, 최대 30분까지 늘린다. 약 두 시간 동안 안 되면 멈춘다.
        const val REGISTER_RETRY_MS = 5_000L
        const val REGISTER_RETRY_MAX_MS = 30 * 60 * 1000L
        const val MAX_REGISTER_ATTEMPTS = 12
        const val MAX_RETRY_AFTER_SECONDS = 24 * 60 * 60L
    }
}
