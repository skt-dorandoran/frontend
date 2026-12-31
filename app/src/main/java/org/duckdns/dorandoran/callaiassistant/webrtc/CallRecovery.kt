package org.duckdns.dorandoran.callaiassistant.webrtc

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 통화 중 음성 연결이 끊기면 [RETRY_MS]마다 다시 잇고, [GIVE_UP_MS] 안에 잇지 못하면 포기한다.
 * 모든 함수는 [scope]의 스레드(메인)에서 호출한다.
 */
class CallRecovery(
    private val scope: CoroutineScope,
    private val onAttempt: (attempt: Int) -> Unit,
    private val onGiveUp: () -> Unit
) {
    private var job: Job? = null
    private val _active = MutableStateFlow(false)

    /** 다시 잇는 중이면 true. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    /** 지금까지 끊겼던 횟수. */
    var count = 0
        private set

    fun onLost() {
        if (job?.isActive == true) return
        count++
        _active.value = true
        job = scope.launch {
            // 잠깐의 끊김은 WebRTC가 스스로 회복하므로 조금 기다린다.
            delay(FIRST_ATTEMPT_MS)
            val attempts = ((GIVE_UP_MS - FIRST_ATTEMPT_MS) / RETRY_MS).toInt()
            for (attempt in 1..attempts) {
                onAttempt(attempt)
                delay(RETRY_MS)
            }
            delay((GIVE_UP_MS - FIRST_ATTEMPT_MS) % RETRY_MS)
            job = null
            _active.value = false
            onGiveUp()
        }
    }

    fun onRestored() {
        job?.cancel()
        job = null
        _active.value = false
    }

    /** 새 통화나 통화 종료 때 이전 상태를 버린다. */
    fun reset() {
        onRestored()
        count = 0
    }

    companion object {
        const val FIRST_ATTEMPT_MS = 1_000L
        const val RETRY_MS = 5_000L

        /** 시그널링 서버가 끊긴 기기를 기다리는 시간과 같다. */
        const val GIVE_UP_MS = 30_000L
    }
}
