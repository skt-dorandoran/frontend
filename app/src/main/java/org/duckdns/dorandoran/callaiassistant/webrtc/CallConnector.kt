package org.duckdns.dorandoran.callaiassistant.webrtc

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 받은 전화가 실제로 연결될 때까지 지켜본다. 신호가 사라졌으면 다시 보내고, [TIMEOUT_MS] 안에 연결되지 않으면 포기한다.
 * 발신자는 상대가 받은 뒤에 시작하므로 벨이 오래 울리는 전화에는 영향이 없다.
 * 모든 함수는 [scope]의 스레드(메인)에서 호출한다.
 */
class CallConnector(
    private val scope: CoroutineScope,
    private val onStep: (Step) -> Unit,
    private val onTimeout: () -> Unit
) {
    enum class Step {
        /** 수신자: 전화를 받았다고 다시 알린다. */
        ACCEPT,

        /** 시그널링 연결이 죽은 것으로 보고 새로 맺는다. */
        RECONNECT,

        /** 발신자: offer를 새로 만들어 보낸다. */
        OFFER
    }

    private var job: Job? = null
    private var offerReceived = false
    private var heard = false

    /** 전화를 받았지만 아직 연결되지 않았으면 true. */
    val active: Boolean get() = job?.isActive == true

    fun start(isCallee: Boolean) {
        if (active) return
        offerReceived = false
        heard = false
        job = scope.launch {
            for (attempt in 1 until (TIMEOUT_MS / RETRY_MS).toInt()) {
                delay(RETRY_MS)
                (if (isCallee) calleeStep(attempt) else callerStep(attempt))?.let(onStep)
            }
            delay(RETRY_MS)
            job = null
            onTimeout()
        }
    }

    /** 시그널링에서 무엇이든 받았을 때. 연결이 살아 있다는 뜻이다. */
    fun onSignal(isOffer: Boolean = false) {
        heard = true
        if (isOffer) offerReceived = true
    }

    /** 연결됐거나 통화가 끝났을 때. */
    fun stop() {
        job?.cancel()
        job = null
    }

    /** offer가 오지 않으면 4초, 10초, 16초에 연결을 바꾸고 그 사이에는 accept를 다시 보낸다. */
    private fun calleeStep(attempt: Int): Step? = when {
        !offerReceived -> if (attempt % 3 == 2) Step.RECONNECT else Step.ACCEPT
        // offer는 왔지만 answer가 사라졌을 수 있다. 새 연결로 돌아가면 서버가 offer를 다시 준다.
        attempt % 3 == 2 && attempt > 2 -> reconnectIfSilent(otherwise = null)
        else -> resetSilence(attempt)
    }

    /** 8초와 14초에 offer를 새로 보낸다. 수신자가 연결을 바꾸는 때와 겹치지 않게 한다. */
    private fun callerStep(attempt: Int): Step? = when {
        attempt % 3 == 1 && attempt > 1 -> reconnectIfSilent(otherwise = Step.OFFER)
        else -> resetSilence(attempt)
    }

    private fun reconnectIfSilent(otherwise: Step?): Step? {
        val step = if (heard) otherwise else Step.RECONNECT
        heard = false
        return step
    }

    private fun resetSilence(attempt: Int): Step? {
        if (attempt == 2) heard = false
        return null
    }

    companion object {
        const val RETRY_MS = 2_000L
        const val TIMEOUT_MS = 20_000L
    }
}

/**
 * 연결되지 못하고 끝난 통화에 보여 줄 안내. 평소처럼 끝난 통화면 null.
 * [reason]은 [WebRtcManager]의 종료 기록에 남는 값이다.
 */
internal fun connectFailureNotice(reason: String?, isCallee: Boolean, answered: Boolean, connected: Boolean): String? = when {
    connected || reason == null || reason == "rejected" -> null
    reason == "remote_hangup" || reason == "remote_left" -> when {
        isCallee -> "상대방이 전화를 끊었습니다"
        answered -> CONNECT_FAILED_NOTICE
        else -> null
    }
    else -> CONNECT_FAILED_NOTICE
}

internal const val CONNECT_FAILED_NOTICE = "전화를 연결하지 못했어요"
