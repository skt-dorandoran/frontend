package org.duckdns.dorandoran.callaiassistant.webrtc

import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.duckdns.dorandoran.callaiassistant.SettingsStore
import org.duckdns.dorandoran.callaiassistant.auth.AuthRequiredException
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import org.duckdns.dorandoran.callaiassistant.util.NetworkUrlUtil
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * 서버가 연결을 닫을 때 답할 종료 코드. 받은 코드를 그대로 돌려준다.
 * 1000은 앱이 통화를 끝낸다는 뜻이라, 답할 수 없는 코드를 받으면 1001을 쓴다.
 */
internal fun closeReply(code: Int): Int = if (code in 1000..1003 || code in 1007..1014) code else 1001

/**
 * 통화 시그널링 전용 매니저 (수신 대기, incoming/accept/reject)
 * WebRTC PeerConnection은 WebRtcManager가 담당
 */
class CallSignalingManager(private val context: Context) {

    companion object {
        private const val TAG = "CallSignalingManager"
        private const val ACCEPT_CONNECT_TIMEOUT_MS = 5_000L
        private const val REJECT_RESEND_MS = 120_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val client by lazy { ApiClient.signaling }
    private val webSocketRef = AtomicReference<WebSocket?>(null)
    private val isStarting = AtomicBoolean(false)
    private val keepListening = AtomicBoolean(false)
    private val reconnectAttempt = AtomicInteger(0)
    private val reconnectScheduled = AtomicBoolean(false)

    /** 마지막으로 거절한 통화와 시각. 죽은 연결로 보냈을 수 있어 다시 연결되면 한 번 더 보낸다. */
    private val lastReject = AtomicReference<Pair<String, Long>?>(null)

    /** 수신 대기 중인지 */
    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    /** 수신 전화 정보 (callId, roomId) - null이면 수신 없음 */
    private val tracker = IncomingCallTracker()
    val incomingCall: StateFlow<IncomingCallInfo?> = tracker.ringing

    /** 현재 호출자(caller) 상태 - incoming 메시지 필터링용 */
    private var isCaller = false
        /** 현재 발신 중인 callId (발신자가 미리 생성해서 보냄) */
        private var currentOutgoingCallId: String? = null

    data class IncomingCallInfo(
        val callId: String,
        val roomId: String,
        val callerNumber: String
    )

    /** 수신 전화 시 콜백 (서비스에서 전체화면 인텐트용) */
    var onIncomingCallReceived: ((IncomingCallInfo) -> Unit)? = null

    /** 통화 종료 시 콜백 (알림 취소 등) */
    var onCallEnded: (() -> Unit)? = null

    /** 원격에서 hangup 신호 수신 시 콜백 (수신 알림 취소용) */
    var onRemoteHangup: (() -> Unit)? = null

    /** WebRTC 시그널링 메시지 콜백 (offer/answer/ice) - WebRtcManager로 전달 */
    var onSignalingMessage: ((String) -> Unit)? = null

    /** 수신 대기 연결이 맺어질 때마다 호출. 통화 중이면 [WebRtcManager]가 통화에 다시 참여한다. */
    var onListeningConnected: (() -> Unit)? = null

    init {
        // 기기 등록이 끝나면 재연결 간격을 기다리지 않고 바로 수신 대기를 시작한다.
        scope.launch(Dispatchers.Default) {
            ApiClient.auth.registered.collect { if (it && keepListening.get()) startListening() }
        }
    }

    /**
     * 앱 시작 시 호출 - room 구독하여 수신 대기
     */
    fun startListening() {
        keepListening.set(true)
        if (webSocketRef.get() != null || _isListening.value) {
            return
        }
        if (!isStarting.compareAndSet(false, true)) {
            return
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                doStartListening()
            }
        }
    }

    private fun doStartListening() {
        if (webSocketRef.get() != null) {
            isStarting.set(false)
            return
        }
        if (NetworkUrlUtil.SIGNALING_URL.isBlank()) {
            Log.e(TAG, "SIGNALING_URL is not configured")
            isStarting.set(false)
            return
        }
        Log.d(TAG, "Start listening...")
        val request = Request.Builder().url(NetworkUrlUtil.SIGNALING_URL).build()
        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                Log.d(TAG, "WS connected (listening)")
                _isListening.value = true
                isStarting.set(false)
                reconnectAttempt.set(0)
                reconnectScheduled.set(false)
                val subscribeMsg = JSONObject().apply {
                    put("type", "subscribe")
                    put("roomId", WEBRTC_ROOM_ID)
                }.toString()
                Log.d(TAG, "WS -> subscribe: $subscribeMsg")
                webSocket.send(subscribeMsg)
                lastReject.getAndSet(null)?.let { (callId, at) ->
                    if (SystemClock.elapsedRealtime() - at < REJECT_RESEND_MS) webSocket.send(rejectMessage(callId))
                }
                scope.launch(Dispatchers.Main.immediate) { onListeningConnected?.invoke() }
                refreshIceServers()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                scope.launch(Dispatchers.Main.immediate) {
                    handleMessage(text)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "WS error: ${t.message}")
                if (webSocketRef.get().let { it != null && it !== webSocket }) return
                _isListening.value = false
                tracker.onConnectionLost()
                webSocketRef.set(null)
                isStarting.set(false)
                // 등록을 기다리던 연결이 실패하는 사이 등록이 끝났으면 바로 연결한다.
                if (t is AuthRequiredException && ApiClient.auth.registered.value) startListening()
                else scheduleReconnect("failure")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                Log.d(TAG, "WS closing: $code")
                webSocket.close(closeReply(code), null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (webSocketRef.get().let { it != null && it !== webSocket }) return
                _isListening.value = false
                tracker.onConnectionLost()
                webSocketRef.set(null)
                isStarting.set(false)
                scheduleReconnect("closed:$code")
            }
        })
        webSocketRef.set(ws)
    }

    /** 응답이 없는 연결을 버리고 바로 다시 연결한다. */
    fun reconnectNow() {
        if (!keepListening.get()) return
        val old = webSocketRef.getAndSet(null)
        _isListening.value = false
        isStarting.set(false)
        startListening()
        old?.cancel()
    }

    private fun scheduleReconnect(reason: String) {
        if (!keepListening.get()) {
            return
        }
        if (!reconnectScheduled.compareAndSet(false, true)) {
            return
        }
        val attempt = reconnectAttempt.incrementAndGet()
        val delayMs = when {
            attempt <= 1 -> 1_000L
            attempt == 2 -> 2_000L
            attempt == 3 -> 4_000L
            attempt == 4 -> 8_000L
            else -> 15_000L
        }
        Log.w(TAG, "Listening socket disconnected ($reason). Reconnect in ${delayMs}ms (attempt=$attempt)")
        scope.launch {
            delay(delayMs)
            reconnectScheduled.set(false)
            if (!keepListening.get()) return@launch
            if (webSocketRef.get() != null || _isListening.value) return@launch
            startListening()
        }
    }

    private fun refreshIceServers() {
        scope.launch(Dispatchers.IO) { ApiClient.iceServers.refreshIfNeeded() }
    }

    private fun handleMessage(text: String) {
        try {
            val msg = JSONObject(text)
            val type = msg.optString("type", "")
            Log.d(TAG, "WS <- $type")
            when (type) {
                "incoming" -> {
                    // 호출자인 경우 incoming 메시지 무시 (자신의 호출을 받지 않기 위함)
                    if (isCaller) {
                        Log.d(TAG, "Ignoring incoming call because we are the caller")
                        return
                    }
                    val callId = msg.optString("callId", "")
                    val roomId = msg.optString("roomId", WEBRTC_ROOM_ID)
                    val callerNumber = msg.optString("callerNumber", "")
                    val calleeNumber = msg.optString("calleeNumber", "")
                    if (calleeNumber.isNotBlank()) {
                        val myNumber = normalizeNumber(SettingsStore.getMyPhoneNumber(context))
                        val targetNumber = normalizeNumber(calleeNumber)
                        if (myNumber.isNotBlank() && targetNumber.isNotBlank() && myNumber != targetNumber) {
                            Log.d(TAG, "Incoming ignored (callee mismatch)")
                            return
                        }
                    }
                    if (callId.isEmpty()) {
                        Log.w(TAG, "Incoming message with empty callId")
                        return
                    }
                    val info = IncomingCallInfo(callId, roomId, callerNumber)
                    if (!tracker.onIncoming(info)) {
                        Log.d(TAG, "Incoming ignored (duplicate, busy or ended): callId=$callId")
                        return
                    }
                    Log.d(TAG, "Incoming call: callId=$callId, onIncomingCallReceived=${onIncomingCallReceived != null}")
                    // 벨이 울리는 동안 TURN 계정을 받아 두면 받자마자 쓸 수 있다.
                    refreshIceServers()
                    onIncomingCallReceived?.invoke(info)
                }
                "hangup" -> {
                    val callId = msg.optString("callId", "")
                    Log.d(TAG, "hangup received for callId=$callId")
                    // incoming call 상태 정리 (수신 알림 취소용)
                    if (tracker.onRemoteEnded(callId)) {
                        onRemoteHangup?.invoke()    // 원격 hangup 콜백 호출 (알림 취소)
                        Log.d(TAG, "Cleared incoming due to hangup")
                    }
                    // hangup 메시지를 WebRtcManager로 전달 (실제 통화 종료 처리)
                    onSignalingMessage?.invoke(text)
                }
                "peer_left" -> {
                    Log.d(TAG, "peer_left received")
                    // incoming call 상태 정리 (수신 알림 취소용)
                    val callId = msg.optString("callId", "")
                    if (!isCaller && tracker.onRemoteEnded(callId)) {
                        Log.d(TAG, "Clearing incoming state due to peer_left")
                        onRemoteHangup?.invoke()    // 원격 hangup 콜백 호출 (알림 취소)
                    }
                    // peer_left 메시지를 WebRtcManager로 전달 (실제 통화 종료 처리)
                    onSignalingMessage?.invoke(text)
                }
                "offer", "answer", "ice", "callee_joined", "joined", "rejected" -> {
                    // WebRTC 시그널링 메시지를 WebRtcManager로 전달
                    onSignalingMessage?.invoke(text)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Parse error: ${e.message}")
        }
    }

    /**
     * 수신 거절 - 끊기 버튼
     */
    fun rejectCall(callId: String) {
        // 연결이 끊긴 상태에서도 화면과 알림은 닫혀야 하므로 전송 여부와 관계없이 정리한다.
        sendReject(callId)
        tracker.onRemoteEnded(callId)
        Log.d(TAG, "Reject sent: $callId")
        
        // 통화 종료 콜백 호출 (알림 취소 등)
        onCallEnded?.invoke()
    }

    /** 받지 않겠다고 서버에 알린다. 이미 끝난 통화면 서버가 무시한다. */
    fun sendReject(callId: String) {
        lastReject.set(callId to SystemClock.elapsedRealtime())
        webSocketRef.get()?.send(rejectMessage(callId))
    }

    private fun rejectMessage(callId: String): String = JSONObject().apply {
        put("type", "reject")
        put("roomId", WEBRTC_ROOM_ID)
        put("callId", callId)
    }.toString()

    /**
     * 수신 수락 - 사용자가 받기를 눌렀을 때만 호출한다. 반드시 listening(구독) 소켓에서 전송되어야 한다.
     * 소켓이 잠깐 끊긴 상태면 다시 연결될 때까지 기다린다.
     * @return 수락을 보냈으면 true. 이미 끝난 전화이거나 연결하지 못했으면 false
     */
    suspend fun acceptCall(callId: String): Boolean {
        if (!_isListening.value) {
            startListening()
            withTimeoutOrNull(ACCEPT_CONNECT_TIMEOUT_MS) { _isListening.first { it } }
        }
        val ws = webSocketRef.get()
        if (ws == null || !_isListening.value) {
            Log.w(TAG, "Cannot accept call: not listening (no websocket)")
            return false
        }
        if (!tracker.accept(callId)) {
            Log.d(TAG, "Accept ignored (already accepted or ended): callId=$callId")
            return false
        }
        ws.send(JSONObject().apply {
            put("type", "accept")
            put("roomId", WEBRTC_ROOM_ID)
            put("callId", callId)
        }.toString())
        Log.d(TAG, "Accept sent: $callId")
        return true
    }

    /**
     * WebRtcManager에서 시그널링 메시지 전송 (listening 소켓 사용)
     * @return 연결이 끊겨 보내지 못했으면 false
     */
    fun sendSignalingMessage(message: String): Boolean {
        val sent = _isListening.value && webSocketRef.get()?.send(message) == true
        if (!sent) Log.w(TAG, "Cannot send signaling: no websocket")
        return sent
    }

    /**
     * 수신 대기 종료 (기존 WebSocket 닫기, WebRtcManager가 새로 연결할 때 사용)
     */
    fun stopListening() {
        keepListening.set(false)
        reconnectScheduled.set(false)
        reconnectAttempt.set(0)
        webSocketRef.get()?.close(1000, "stop")
        webSocketRef.set(null)
        _isListening.value = false
        tracker.onConnectionLost()
        isStarting.set(false)
        Log.d(TAG, "Stop listening")
    }

    /**
     * 원격 hangup 수신 - 수신 상태 취소 (알림 취소용)
     * (B가 수신 알림 상태일 때 A가 hangup을 보낸 경우 처리)
     */
    fun handleRemoteHangup() {
        tracker.clear()
        onRemoteHangup?.invoke()
        Log.d(TAG, "Remote hangup handled - incoming call cleared")
    }

    /**
     * 호출자 모드 시작 (incoming 메시지 필터링)
     */
    fun markAsCaller() {
        isCaller = true
        Log.d(TAG, "Marked as caller - will ignore incoming messages")
    }

    /**
     * 호출자: 현재 열려있는 listening WebSocket을 통해 room에 'call'을 보냄
     * 서버는 이 메시지를 받고 call을 생성하여 다른 참가자에게 알림을 보낼 것입니다.
     */
    fun initiateCall(callerNumber: String, calleeNumber: String): String {
        val ws = webSocketRef.get()
        if (ws == null) {
            Log.w(TAG, "Cannot initiate call: not listening (no websocket)")
            return ""
        }
        val newCallId = java.util.UUID.randomUUID().toString()
        currentOutgoingCallId = newCallId
        val callMsg = JSONObject().apply {
            put("type", "call")
            put("roomId", WEBRTC_ROOM_ID)
            put("callId", newCallId)
            put("callerNumber", callerNumber)
            put("calleeNumber", normalizeNumber(calleeNumber))
        }.toString()
        ws.send(callMsg)
        Log.d(TAG, "Call initiated via signaling socket - callId=$newCallId")
        return newCallId
    }

    private fun normalizeNumber(number: String): String {
        return number.filter { it.isDigit() }
    }

    /**
     * 호출자 모드 종료
     */
    fun clearCallerMode() {
        isCaller = false
        currentOutgoingCallId = null
        Log.d(TAG, "Cleared caller mode")
    }

    /**
     * 수신 화면 닫기 (incoming 상태만 초기화)
     */
    fun clearIncoming() {
        tracker.clear()
    }

    /**
     * 인텐트로부터 수신 전화 설정 (전체화면 인텐트에서 호출)
     * @return 아직 받을 수 있는 전화면 true
     */
    fun setIncomingFromIntent(info: IncomingCallInfo): Boolean = tracker.restore(info)

    /** 받지 못한 전화를 정리한다. 통화 중인 전화에는 영향이 없다. */
    fun dismissIncoming(callId: String) {
        tracker.dismiss(callId)
    }

    /** 발신자가 끊었거나 거절해서 이미 끝난 전화인지 */
    fun isCallEnded(callId: String): Boolean = tracker.isEnded(callId)
}
