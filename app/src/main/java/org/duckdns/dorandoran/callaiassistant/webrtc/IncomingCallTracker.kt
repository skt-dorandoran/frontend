package org.duckdns.dorandoran.callaiassistant.webrtc

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.duckdns.dorandoran.callaiassistant.webrtc.CallSignalingManager.IncomingCallInfo

/**
 * 수신 전화 한 건의 상태(울림, 수락, 종료)를 관리한다.
 * 이미 받았거나 끝난 전화가 늦게 도착한 알림이나 다시 만들어진 화면 때문에 되살아나지 않게 한다.
 */
class IncomingCallTracker {
    private val _ringing = MutableStateFlow<IncomingCallInfo?>(null)

    /** 울리고 있는 전화. 받거나 끝나면 null. */
    val ringing: StateFlow<IncomingCallInfo?> = _ringing.asStateFlow()

    private var acceptedCallId: String? = null
    private var endedCallId: String? = null

    /** 서버가 알린 새 수신 전화. 울려야 하면 true. */
    @Synchronized
    fun onIncoming(info: IncomingCallInfo): Boolean {
        if (info.callId.isBlank() || info.callId == endedCallId) return false
        if (acceptedCallId != null || _ringing.value != null) return false
        _ringing.value = info
        return true
    }

    /** 알림에서 화면을 열 때 전화 정보를 되돌린다. 아직 받을 수 있는 전화면 true. */
    @Synchronized
    fun restore(info: IncomingCallInfo): Boolean {
        if (info.callId.isBlank() || info.callId == endedCallId) return false
        if (acceptedCallId != null) return false
        _ringing.value = info
        return true
    }

    /** 사용자가 받은 전화로 표시한다. 이미 끝났거나 다른 전화를 받은 상태면 false. */
    @Synchronized
    fun accept(callId: String): Boolean {
        if (callId.isBlank() || callId == endedCallId || acceptedCallId != null) return false
        acceptedCallId = callId
        _ringing.value = null
        return true
    }

    /** 상대방이 끊었거나 사용자가 거절한 전화를 정리한다. 울리던 전화였으면 true. */
    @Synchronized
    fun onRemoteEnded(callId: String): Boolean {
        if (callId.isBlank()) return false
        endedCallId = callId
        // 받은 직후 끊긴 경우에도 다음 전화를 받을 수 있게 한다.
        if (acceptedCallId == callId) acceptedCallId = null
        if (_ringing.value?.callId != callId) return false
        _ringing.value = null
        return true
    }

    /** 연결하지 못한 전화를 정리한다. 이미 받은 전화에는 영향이 없다. */
    @Synchronized
    fun dismiss(callId: String) {
        if (acceptedCallId != callId) onRemoteEnded(callId)
    }

    @Synchronized
    fun isEnded(callId: String): Boolean = callId == endedCallId

    /** 통화가 끝났을 때 정리한다. */
    @Synchronized
    fun clear() {
        (acceptedCallId ?: _ringing.value?.callId)?.let { endedCallId = it }
        acceptedCallId = null
        _ringing.value = null
    }

    /** 시그널링 연결이 끊겨 울림 상태를 알 수 없게 됐을 때. 알림에서 다시 받을 수 있도록 종료로 보지는 않는다. */
    @Synchronized
    fun onConnectionLost() {
        _ringing.value = null
    }
}
