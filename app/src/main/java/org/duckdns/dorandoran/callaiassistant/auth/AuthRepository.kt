package org.duckdns.dorandoran.callaiassistant.auth

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AuthState {
    /** 접속 코드를 등록하지 않음 */
    UNREGISTERED,

    /** 토큰이 있어 전화와 AI 기능을 쓸 수 있음 */
    REGISTERED,

    /** 서버가 토큰을 거부했거나 만료되어 접속 코드를 다시 입력해야 함 */
    REJECTED
}

/** 통화 중 소리나 AI 기능(자막, 추천 답변, 보정, 음성 클론)을 쓸 수 없는 이유 */
enum class AiNotice(val message: String, val blocksCaptions: Boolean) {
    /** 통화 연결이 끊겨 다시 잇는 중. 다른 안내보다 먼저 보여 준다. */
    RECONNECTING("다시 연결하고 있어요. 지금은 소리가 전달되지 않아요.", true),
    CODE_REQUIRED(
        "접속 코드를 등록하지 않아 자막과 AI 기능을 쓸 수 없어요. 통화가 끝난 뒤 설정 > 접속 코드에서 등록해 주세요.",
        true
    ),
    CODE_REJECTED(
        "접속 코드를 다시 입력해야 자막과 AI 기능을 쓸 수 있어요. 통화가 끝난 뒤 설정 > 접속 코드에서 입력해 주세요.",
        true
    ),
    CAPTION_RATE_LIMITED("자막을 너무 많이 사용해 잠시 멈췄어요. 통화는 계속됩니다.", true),
    CAPTION_UNAVAILABLE("자막 서버에 연결하지 못해 자막이 나오지 않아요. 통화는 계속됩니다.", true),
    RATE_LIMITED("AI 기능을 너무 많이 사용했어요. 잠시 후 다시 시도해 주세요.", false),

    /** 서버가 쓰는 외부 AI의 사용량이 떨어짐. 보정과 추천 답변에만 해당한다. */
    AI_QUOTA_EXCEEDED("AI 사용량을 다 써서 보정과 새 추천 답변을 쓸 수 없어요. 통화와 자막은 계속됩니다.", false),
    AI_UNAVAILABLE("지금은 AI 보정과 새 추천 답변을 쓸 수 없어요. 통화와 자막은 계속됩니다.", false),
    VOICE_RETRAIN_REQUIRED(
        "이 기기에서 만든 음성 모델이 아니어서 기본 목소리로 전달했어요. 설정 > 음성 클론에서 다시 학습해 주세요.",
        false
    )
}

/** 토큰과 인증 상태를 관리한다. 여러 스레드에서 함께 쓴다. */
class AuthRepository(
    private val store: TokenStore,
    private val api: AuthApi,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val stateLock = Any()
    private val refreshLock = Any()
    private var token: AuthToken? = store.load()
    private var callNotice: AiNotice? = null
    @Volatile
    private var nextRefreshAtMs = 0L

    private val _state = MutableStateFlow(if (token != null) AuthState.REGISTERED else AuthState.UNREGISTERED)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val _notice = MutableStateFlow<AiNotice?>(null)

    /** 사용자에게 보여 줄 안내. 문제가 없으면 null. */
    val notice: StateFlow<AiNotice?> = _notice.asStateFlow()

    init {
        updateNotice()
    }

    /** 저장된 토큰. 기기 시계가 틀릴 수 있으므로 만료 여부는 서버의 401 응답으로 판단한다. */
    fun currentToken(): AuthToken? = synchronized(stateLock) { token }

    /** 접속 코드를 등록한다. 코드는 저장하지 않는다. */
    fun register(accessCode: String): AuthResult {
        val result = api.register(accessCode.trim())
        if (result is AuthResult.Success) accept(result.token)
        return result
    }

    fun needsRefresh(): Boolean =
        now() >= nextRefreshAtMs && synchronized(stateLock) { token?.needsRefresh(now()) == true }

    /** 남은 기간이 절반 이하면 갱신한다. 동시에 불러도 요청은 한 번만 보낸다. */
    fun refreshIfNeeded() = synchronized(refreshLock) {
        // 먼저 들어온 스레드가 갱신했거나 방금 실패했으면 여기서 끝난다.
        if (!needsRefresh()) return@synchronized
        currentToken()?.let(::refresh)
    }

    /**
     * WebSocket 핸드셰이크 거부(403)는 토큰 문제인지 알 수 없으므로 갱신 요청으로 확인한다.
     * @return 쓸 수 있는 토큰이 있으면 true
     */
    fun confirmToken(used: AuthToken): Boolean = synchronized(refreshLock) {
        val current = currentToken() ?: return@synchronized false
        // 다른 연결이 이미 확인하고 갱신했으면 다시 요청하지 않는다.
        if (current !== used) return@synchronized true
        refresh(current) is AuthResult.Success
    }

    private fun refresh(current: AuthToken): AuthResult {
        val result = api.refresh(current)
        when (result) {
            is AuthResult.Success -> synchronized(stateLock) {
                // 갱신하는 동안 접속 코드를 다시 등록했으면 새로 받은 토큰을 그대로 둔다.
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
        _state.value = AuthState.REJECTED
        updateNotice()
    }

    /** 끝난 통화의 안내가 다음 통화에 남지 않게 지운다. */
    fun onCallEnded() = setCallNotice(null)

    /** 통화 중 알게 된 문제를 알린다. 자막을 막는 안내가 있으면 덮어쓰지 않는다. */
    fun report(notice: AiNotice) = synchronized(stateLock) {
        if (callNotice?.blocksCaptions == true && !notice.blocksCaptions) return@synchronized
        setCallNotice(notice)
    }

    /** 끊겼던 자막 연결이 돌아오면 안내를 지운다. */
    fun onCaptionConnected() = synchronized(stateLock) {
        if (callNotice == AiNotice.CAPTION_UNAVAILABLE) setCallNotice(null)
    }

    fun clearRateLimit() = synchronized(stateLock) {
        if (callNotice == AiNotice.RATE_LIMITED) setCallNotice(null)
    }

    /** 보정이나 추천 답변이 다시 되면 안내를 지운다. */
    fun onAiTextSucceeded() = synchronized(stateLock) {
        if (callNotice == AiNotice.AI_QUOTA_EXCEEDED || callNotice == AiNotice.AI_UNAVAILABLE) setCallNotice(null)
    }

    private fun accept(newToken: AuthToken) = synchronized(stateLock) {
        token = newToken
        store.save(newToken)
        nextRefreshAtMs = 0L
        callNotice = null
        _state.value = AuthState.REGISTERED
        updateNotice()
    }

    private fun setCallNotice(notice: AiNotice?) = synchronized(stateLock) {
        callNotice = notice
        updateNotice()
    }

    private fun updateNotice() {
        _notice.value = when (_state.value) {
            AuthState.UNREGISTERED -> AiNotice.CODE_REQUIRED
            AuthState.REJECTED -> AiNotice.CODE_REJECTED
            AuthState.REGISTERED -> callNotice
        }
    }

    private companion object {
        const val REFRESH_RETRY_MS = 10 * 60 * 1000L
    }
}
