package org.duckdns.dorandoran.callaiassistant

import android.media.AudioManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.PowerManager
import android.telecom.Call
import android.util.Log
import android.view.WindowManager
import android.view.View
import android.widget.Toast
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.lifecycle.viewmodel.compose.viewModel
import android.content.Intent
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.duckdns.dorandoran.callaiassistant.data.CallLogRepository
import org.duckdns.dorandoran.callaiassistant.tts.TtsManager
import org.duckdns.dorandoran.callaiassistant.tts.SherpaOnnxTtsManager
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneStore
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneTtsApi
import org.duckdns.dorandoran.callaiassistant.CallAudioHelper
import org.duckdns.dorandoran.callaiassistant.InCallManager
import org.duckdns.dorandoran.callaiassistant.ui.screens.CallState
import org.duckdns.dorandoran.callaiassistant.ui.screens.InCallScreen
import org.duckdns.dorandoran.callaiassistant.ui.screens.WebRtcInCallScreen
import org.duckdns.dorandoran.callaiassistant.webrtc.CallAudioManager
import org.duckdns.dorandoran.callaiassistant.webrtc.CallSignalingManager
import org.duckdns.dorandoran.callaiassistant.webrtc.WEBRTC_ROOM_ID
import org.duckdns.dorandoran.callaiassistant.ui.theme.CallaiassistantTheme
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcManager
import org.duckdns.dorandoran.callaiassistant.ui.viewmodel.CallViewModel
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcConnectionState
import org.duckdns.dorandoran.callaiassistant.util.ContactLookupUtil
import org.duckdns.dorandoran.callaiassistant.util.formatPhoneNumberByRule
import org.duckdns.dorandoran.callaiassistant.util.rememberContactsVersion

class InCallActivity : ComponentActivity() {
    companion object {
        private const val TAG = "InCallActivity"
        @Volatile
        var isVisible: Boolean = false
    }
    /** 알림의 받기 버튼으로 들어온 전화. 화면에서 한 번 더 누르지 않고 바로 받는다. */
    private var answerRequest by mutableStateOf<CallSignalingManager.IncomingCallInfo?>(null)

    // 다이얼 화면에서 시작되었는지 추적 (통화 종료 후 다이얼 화면 복귀 여부 결정)
    private var isFromDialer = false
    private var proximityScreenOffEnabled = false
    private var proximityWakeLock: PowerManager.WakeLock? = null
    private var proximitySensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    private var proximitySensorListener: SensorEventListener? = null
    private var proximityFallbackActive = false
    private var screenTemporarilyDimmedByProximity = false
    private var defaultScreenBrightness: Float? = null
    private var proximityBlackoutView: View? = null
    private var proximityLastNear: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 잠금 화면 위에 표시 및 화면 켜기 설정 (API별 호환 처리, 권한 필요 없음)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        // 추가: 화면 끄기 방지 (선택사항)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        
        // 다이얼 화면에서 시작되었는지 확인
        isFromDialer = intent?.getBooleanExtra("from_dialer", false) ?: false
        
        // 화면이 다시 만들어질 때는 이전 인텐트를 다시 처리하지 않는다(받은 전화를 또 받지 않도록).
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        enableEdgeToEdge()

        // 전체화면: 소프트키(네비게이션 바) 숨기기
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        // 뒤로가기 비활성화 (통화 중 실수로 종료 방지)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // 아무 동작 안 함 - 뒤로가기 무시
            }
        })

        setContent {
            CallaiassistantTheme {
                val callSignalingManager = (application as? CallApp)?.callSignalingManager
                val localContext = LocalContext.current
                val contactsVersion = rememberContactsVersion(localContext)
                val callAudioManager = remember { CallAudioManager(applicationContext) }
                val webRtcManager = remember {
                    callSignalingManager?.let { WebRtcManager(applicationContext, it) }
                }
                var isAccepting by remember { mutableStateOf(false) }
                var isAccepted by remember { mutableStateOf(false) }
                var isSessionEnded by remember { mutableStateOf(false) }
                val coroutineScope = rememberCoroutineScope()
                var webrtcPhoneNumber by remember { mutableStateOf("") }
                val incomingCallState = callSignalingManager?.incomingCall
                val incomingCall by incomingCallState?.collectAsState() ?: remember { mutableStateOf(null) }
                val incomingDisplayInfo by produceState(
                    initialValue = ContactLookupUtil.DisplayInfo(primary = "상대방", secondary = ""),
                    key1 = incomingCall?.callerNumber,
                    key2 = contactsVersion
                ) {
                    value = ContactLookupUtil.resolveDisplayInfo(localContext, incomingCall?.callerNumber.orEmpty())
                }
                val webRtcConnectionState by (webRtcManager?.connectionState?.collectAsState()
                    ?: remember { mutableStateOf(WebRtcConnectionState.DISCONNECTED) })

                LaunchedEffect(incomingCall) {
                    if (incomingCall != null) {
                        webrtcPhoneNumber = incomingCall!!.callerNumber
                    }
                }

                // 앱 복귀/재생성 시에도 WebRTC 연결 상태를 기준으로 통화 화면을 복원한다.
                LaunchedEffect(webRtcConnectionState) {
                    if (webRtcConnectionState != WebRtcConnectionState.DISCONNECTED && !isAccepted) {
                        isAccepted = true
                    }
                }
                
                // 받기 버튼(수신 화면 또는 알림)을 눌렀을 때만 호출한다.
                // 이 함수가 수락을 보내기 전에는 마이크, STT, 안내 멘트를 시작하지 않는다.
                fun answer(info: CallSignalingManager.IncomingCallInfo) {
                    if (isAccepting || isAccepted) return
                    isAccepting = true
                    startService(Intent(this@InCallActivity, CallListeningService::class.java).apply {
                        action = CallListeningService.ACTION_CALL_HANDLED
                    })
                    coroutineScope.launch {
                        val accepted = callSignalingManager?.acceptCall(info.callId) == true
                        if (!accepted) {
                            showCallUnavailableMessage(info.callId)
                            callSignalingManager?.dismissIncoming(info.callId)
                            finish()
                            return@launch
                        }
                        webrtcPhoneNumber = info.callerNumber
                        isAccepted = true
                        callAudioManager.start()
                        webRtcManager?.joinAsCallee(info.callId)
                    }
                }

                LaunchedEffect(answerRequest) {
                    answerRequest?.let {
                        answerRequest = null
                        answer(it)
                    }
                }

                // 통화 중에 화면이 사라지면 마이크가 켜진 채로 남지 않도록 통화를 정리한다.
                DisposableEffect(Unit) {
                    onDispose {
                        if (isAccepted && !isSessionEnded) {
                            callAudioManager.stop()
                            webRtcManager?.hangup()
                            callSignalingManager?.clearIncoming()
                        }
                    }
                }

                // 원격에서 hangup을 받아 incomingCall이 null이 된 경우 액티비티 종료
                LaunchedEffect(incomingCall, isAccepting, isAccepted, webRtcConnectionState) {
                    if (incomingCall == null &&
                        !isAccepting &&
                        !isAccepted &&
                        webRtcConnectionState == WebRtcConnectionState.DISCONNECTED &&
                        InCallManager.getPrimaryCall() == null
                    ) {
                        // 받기 전에 상대방이 끊었거나 실제 통화가 없으면 종료
                        finish()
                    }
                }

                var shownCall by remember { mutableStateOf(incomingCall) }
                LaunchedEffect(incomingCall) {
                    incomingCall?.let { shownCall = it }
                }
                val ringingCall = incomingCall ?: shownCall.takeIf { isAccepting }

                if (ringingCall != null &&
                    !isAccepted &&
                    webRtcConnectionState == WebRtcConnectionState.DISCONNECTED
                ) {
                    val info = ringingCall
                    org.duckdns.dorandoran.callaiassistant.ui.screens.IncomingCallScreen(
                        callerName = incomingDisplayInfo.primary,
                        callerNumber = incomingDisplayInfo.secondary,
                        onAccept = {
                            answer(info)
                        },
                        onReject = {
                            startService(Intent(this@InCallActivity, CallListeningService::class.java).apply {
                                action = CallListeningService.ACTION_CALL_HANDLED
                            })
                            // 거절 전송 후 종료
                            info.callId.let { id -> callSignalingManager?.rejectCall(id) }
                            finish()
                        }
                    )
                } else if (isAccepted || webRtcConnectionState != WebRtcConnectionState.DISCONNECTED) {
                    WebRtcCallContent(
                        phoneNumber = webrtcPhoneNumber,
                        webRtcManager = webRtcManager,
                        callAudioManager = callAudioManager,
                        onEndCall = {
                            isSessionEnded = true
                            callAudioManager.stop()
                            webRtcManager?.hangup()
                            callSignalingManager?.clearIncoming()
                            callSignalingManager?.clearCallerMode()
                            callSignalingManager?.startListening()
                            startCallListeningService()
                            if (isFromDialer) {
                                val intent = Intent(this@InCallActivity, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                startActivity(intent)
                            }
                            finish()
                        },
                        onRemoteDisconnected = {
                            isSessionEnded = true
                            callAudioManager.stop()
                            webRtcManager?.hangup()
                            callSignalingManager?.clearIncoming()
                            callSignalingManager?.clearCallerMode()
                            callSignalingManager?.startListening()
                            startCallListeningService()
                            if (isFromDialer) {
                                val intent = Intent(this@InCallActivity, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                startActivity(intent)
                            }
                            finish()
                        },
                        onDirectModeProximityActiveChanged = { enabled ->
                            setProximityScreenOffEnabled(enabled)
                        }
                    )
                } else {
                    InCallContent(
                        onFinish = { 
                            // 다이얼 화면에서 시작된 경우만 다이얼 화면으로 복귀
                            if (isFromDialer) {
                                val intent = Intent(this@InCallActivity, MainActivity::class.java).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                startActivity(intent)
                            }
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    /** 수신 알림에서 온 인텐트를 처리한다. 받기 버튼으로 들어온 경우에만 바로 받는다. */
    private fun handleIncomingIntent(intent: Intent?) {
        val action = intent?.action
        if (action != CallListeningService.ACTION_INCOMING_CALL &&
            action != CallListeningService.ACTION_ANSWER_CALL
        ) return
        val callId = intent.getStringExtra(CallListeningService.EXTRA_CALL_ID).orEmpty()
        if (callId.isEmpty()) return
        val info = CallSignalingManager.IncomingCallInfo(
            callId = callId,
            roomId = intent.getStringExtra(CallListeningService.EXTRA_ROOM_ID) ?: WEBRTC_ROOM_ID,
            callerNumber = intent.getStringExtra(CallListeningService.EXTRA_CALLER_NUMBER).orEmpty()
        )
        persistLatestCallNumber(info.callerNumber)
        val answerable = (application as? CallApp)?.callSignalingManager?.setIncomingFromIntent(info) == true
        if (action != CallListeningService.ACTION_ANSWER_CALL) return
        if (answerable) {
            answerRequest = info
        } else {
            showCallUnavailableMessage(callId)
        }
    }

    private fun showCallUnavailableMessage(callId: String) {
        val ended = (application as? CallApp)?.callSignalingManager?.isCallEnded(callId) == true
        val message = if (ended) "상대방이 전화를 끊었습니다" else "전화를 연결하지 못했습니다"
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            // 복귀 시에도 소프트키 숨김 유지
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.navigationBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
    }

    override fun onStart() {
        super.onStart()
        isVisible = true
        refreshProximityWakeLock()
    }

    override fun onStop() {
        super.onStop()
        isVisible = false
        stopProximitySensorFallback()
        restoreScreenAfterProximityFallback()
        releaseProximityWakeLock()
    }

    override fun onDestroy() {
        stopProximitySensorFallback()
        restoreScreenAfterProximityFallback()
        releaseProximityWakeLock()
        removeProximityBlackoutView()
        proximityWakeLock = null
        super.onDestroy()
    }

    private fun startCallListeningService() {
        startForegroundService(Intent(this, CallListeningService::class.java))
    }

    private fun persistLatestCallNumber(number: String) {
        val normalized = number.filter { it.isDigit() }
        if (normalized.isBlank()) return
        getSharedPreferences("app_prefs", MODE_PRIVATE)
            .edit()
            .putString("last_called_phone_number", normalized)
            .apply()
    }

    private fun setProximityScreenOffEnabled(enabled: Boolean) {
        if (proximityScreenOffEnabled == enabled) return
        proximityScreenOffEnabled = enabled
        Log.d(TAG, "Proximity mode changed: enabled=$enabled")
        refreshProximityWakeLock()
    }

    @Suppress("DEPRECATION")
    private fun refreshProximityWakeLock() {
        if (proximityScreenOffEnabled && isVisible) {
            setKeepScreenOnEnabled(false)
            acquireProximityWakeLock()
            startProximitySensorFallback()
        } else {
            stopProximitySensorFallback()
            restoreScreenAfterProximityFallback()
            releaseProximityWakeLock()
            setKeepScreenOnEnabled(true)
        }
    }

    @Suppress("DEPRECATION")
    private fun acquireProximityWakeLock(): Boolean {
        try {
            val powerManager = getSystemService(POWER_SERVICE) as PowerManager
            if (!powerManager.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
                Log.w(TAG, "PROXIMITY_SCREEN_OFF_WAKE_LOCK is not supported on this device")
                return false
            }
            val wakeLock = proximityWakeLock ?: run {
                powerManager.newWakeLock(
                    PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                    "$packageName:InCallProximity"
                ).also { proximityWakeLock = it }
            }
            if (!wakeLock.isHeld) {
                wakeLock.acquire()
                Log.d(TAG, "Proximity screen-off enabled")
            }
            return true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to enable proximity screen-off: ${t.message}")
            return false
        }
    }

    private fun releaseProximityWakeLock() {
        try {
            val wakeLock = proximityWakeLock ?: return
            if (wakeLock.isHeld) {
                wakeLock.release()
                Log.d(TAG, "Proximity screen-off disabled")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to disable proximity screen-off: ${t.message}")
        }
    }

    private fun setKeepScreenOnEnabled(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun startProximitySensorFallback() {
        if (proximityFallbackActive) return
        val sensorManager = proximitySensorManager ?: run {
            (getSystemService(SENSOR_SERVICE) as? SensorManager)?.also { proximitySensorManager = it }
        } ?: run {
            Log.w(TAG, "No SensorManager available for proximity fallback")
            return
        }

        val sensor = proximitySensor ?: run {
            sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.also { proximitySensor = it }
        } ?: run {
            Log.w(TAG, "No proximity sensor available for fallback")
            return
        }

        val listener = proximitySensorListener ?: object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val value = event.values.firstOrNull() ?: return
                val nearThreshold = minOf(5f, sensor.maximumRange)
                val isNear = value < nearThreshold
                if (proximityLastNear != isNear) {
                    proximityLastNear = isNear
                    Log.d(TAG, "Proximity sensor changed: value=$value, near=$isNear, threshold=$nearThreshold")
                }
                applyProximityFallbackScreenState(isNear)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }.also { proximitySensorListener = it }

        val registered = sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        proximityFallbackActive = registered
        if (registered) {
            Log.d(TAG, "Proximity fallback sensor listener started")
        } else {
            Log.w(TAG, "Failed to register proximity fallback sensor listener")
        }
    }

    private fun stopProximitySensorFallback() {
        if (!proximityFallbackActive) return
        val sensorManager = proximitySensorManager ?: return
        val listener = proximitySensorListener ?: return
        sensorManager.unregisterListener(listener)
        proximityFallbackActive = false
        proximityLastNear = null
        Log.d(TAG, "Proximity fallback sensor listener stopped")
    }

    private fun applyProximityFallbackScreenState(isNear: Boolean) {
        if (isNear) {
            if (screenTemporarilyDimmedByProximity) return
            val lp = window.attributes
            if (defaultScreenBrightness == null) {
                defaultScreenBrightness = lp.screenBrightness
            }
            lp.screenBrightness = 0f
            window.attributes = lp
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
            showProximityBlackoutView()
            screenTemporarilyDimmedByProximity = true
            Log.d(TAG, "Proximity fallback: screen dimmed")
        } else {
            restoreScreenAfterProximityFallback()
        }
    }

    private fun restoreScreenAfterProximityFallback() {
        if (!screenTemporarilyDimmedByProximity) return
        val lp = window.attributes
        lp.screenBrightness = defaultScreenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        hideProximityBlackoutView()
        defaultScreenBrightness = null
        screenTemporarilyDimmedByProximity = false
        Log.d(TAG, "Proximity fallback: screen restored")
    }

    private fun ensureProximityBlackoutView(): View {
        proximityBlackoutView?.let { return it }
        val view = View(this).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            visibility = View.GONE
            isClickable = true
            isFocusable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val decor = window.decorView as? FrameLayout
        decor?.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        proximityBlackoutView = view
        return view
    }

    private fun showProximityBlackoutView() {
        val view = ensureProximityBlackoutView()
        view.visibility = View.VISIBLE
        view.bringToFront()
    }

    private fun hideProximityBlackoutView() {
        proximityBlackoutView?.visibility = View.GONE
    }

    private fun removeProximityBlackoutView() {
        val view = proximityBlackoutView ?: return
        (window.decorView as? FrameLayout)?.removeView(view)
        proximityBlackoutView = null
    }
}

@Composable
private fun WebRtcCallContent(
    phoneNumber: String,
    webRtcManager: WebRtcManager?,
    callAudioManager: CallAudioManager,
    onEndCall: () -> Unit,
    onRemoteDisconnected: () -> Unit,
    onDirectModeProximityActiveChanged: (Boolean) -> Unit = {}
) {
    val manager = webRtcManager ?: run {
        LaunchedEffect(Unit) { onEndCall() }
        return
    }
    val context = LocalContext.current
    val callViewModel: CallViewModel = viewModel()
    val connectionState by manager.connectionState.collectAsState()
    var callDuration by remember { mutableLongStateOf(0L) }
    var remoteSttStarted by remember { mutableStateOf(false) }
    var localSttStarted by remember { mutableStateOf(false) }
    var hasActiveConversationSession by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        manager.onRemoteDisconnected = { onRemoteDisconnected() }
    }

    LaunchedEffect(connectionState) {
        val callActive =
            connectionState != org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcConnectionState.DISCONNECTED
        if (callActive && !remoteSttStarted) {
            manager.startRemoteStt(context.applicationContext, callViewModel)
            remoteSttStarted = true
        } else if (!callActive && remoteSttStarted) {
            manager.stopRemoteStt()
            remoteSttStarted = false
        }
    }

    LaunchedEffect(connectionState) {
        val callActive =
            connectionState != org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcConnectionState.DISCONNECTED
        if (callActive && !localSttStarted) {
            manager.startLocalStt(context.applicationContext, callViewModel)
            localSttStarted = true
        } else if (!callActive && localSttStarted) {
            manager.stopLocalStt()
            localSttStarted = false
        }
    }

    LaunchedEffect(connectionState, phoneNumber) {
        val callActive = connectionState != org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcConnectionState.DISCONNECTED
        if (callActive && !hasActiveConversationSession) {
            val normalizedNumber = phoneNumber.ifBlank { "unknown" }
            val sessionKey = "$normalizedNumber-${System.currentTimeMillis()}"
            callViewModel.startNewConversationSession(sessionKey)
            hasActiveConversationSession = true
        } else if (!callActive && hasActiveConversationSession) {
            callViewModel.endConversationSession()
            hasActiveConversationSession = false
        }
    }

    LaunchedEffect(connectionState) {
        if (connectionState == org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcConnectionState.IN_CALL) {
            while (true) {
                delay(1000)
                callDuration += 1
            }
        } else {
            callDuration = 0L
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (remoteSttStarted) {
                manager.stopRemoteStt()
                remoteSttStarted = false
            }
            if (localSttStarted) {
                manager.stopLocalStt()
                localSttStarted = false
            }
            if (hasActiveConversationSession) {
                callViewModel.endConversationSession()
                hasActiveConversationSession = false
            }
        }
    }

    val logMessages by manager.logMessages.collectAsState()
    WebRtcInCallScreen(
        phoneNumber = phoneNumber,
        connectionState = connectionState,
        callDurationSeconds = callDuration,
        webRtcManager = manager,
        logMessages = logMessages,
        onEndCall = onEndCall,
        onSpeakerphoneToggle = { isOn ->
            callAudioManager.setSpeakerphone(isOn)
            manager.setSpeakerphoneHint(isOn)
        },
        onLocalAudioTransmissionToggle = { enabled ->
            manager.setLocalAudioTransmissionEnabled(enabled)
        },
        onDirectModeProximityActiveChanged = onDirectModeProximityActiveChanged,
        viewModel = callViewModel
    )
}

private fun formatDisplayNumber(number: String): String {
    return formatPhoneNumberByRule(number)
}

@Composable
private fun InCallContent(onFinish: () -> Unit) {
    val context = LocalContext.current
    val contactsVersion = rememberContactsVersion(context)
    val voiceId = VoiceCloneStore.getVoiceId(context)
    val isVoiceCloneEnabled = SettingsStore.isVoiceCloneEnabled(context)
    val coroutineScope = rememberCoroutineScope()
    val call = remember { InCallManager.getPrimaryCall() }
    var contactName by remember { mutableStateOf<String?>(null) }
    var callDuration by remember { mutableLongStateOf(0L) }
    var callState by remember { mutableStateOf(CallState.DIALING) }
    var callStartTime by remember { mutableStateOf<Long?>(null) }
    val repository = remember { CallLogRepository(context) }
    val audioManager = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager }
    var tts by remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    val isSpeakerOn by InCallManager.speakerState

    if (call == null) {
        LaunchedEffect(Unit) { onFinish() }
        return
    }

    val number = InCallManager.getCallNumber(call)

    LaunchedEffect(number, contactsVersion) {
        contactName = repository.getContactName(number)
    }

    DisposableEffect(call) {
        val callback = object : Call.Callback() {
            override fun onStateChanged(c: Call, state: Int) {
                callState = when (state) {
                    Call.STATE_DIALING -> CallState.DIALING
                    Call.STATE_RINGING -> CallState.RINGING
                    Call.STATE_ACTIVE -> {
                        callStartTime = System.currentTimeMillis()
                        CallState.ACTIVE
                    }
                    Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTING -> {
                        onFinish()
                        CallState.ENDED
                    }
                    else -> CallState.DIALING
                }
            }
        }
        call.registerCallback(callback)
        callState = when (call.state) {
            Call.STATE_RINGING -> CallState.RINGING
            Call.STATE_ACTIVE -> {
                callStartTime = System.currentTimeMillis()
                CallState.ACTIVE
            }
            else -> CallState.DIALING
        }
        onDispose { call.unregisterCallback(callback) }
    }

    // 통화 연결 시 오디오 모드 및 TTS 초기화
    LaunchedEffect(callState) {
        if (callState == CallState.ACTIVE) {
            CallAudioHelper.setCallAudioMode(audioManager)
            if (voiceId.isNullOrBlank()) {
                if (tts == null) {
                    tts = TtsManager.initializeForCall(
                        context = context,
                        onReady = { t ->
                            tts = t
                            ttsReady = true
                        }
                    )
                }
            } else {
                // 음성 클론 모델이 있으면 내장 TTS 미사용, SherpaOnnxTtsManager만 사용
                ttsReady = true
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            TtsManager.shutdown(tts)
            CallAudioHelper.restoreAudioMode(audioManager)
        }
    }

    LaunchedEffect(callState, callStartTime) {
        while (callState == CallState.ACTIVE && callStartTime != null) {
            delay(1000)
            callStartTime?.let { start ->
                callDuration = (System.currentTimeMillis() - start) / 1000
            }
        }
    }

    InCallScreen(
        phoneNumber = number,
        contactName = contactName,
        callState = callState,
        callDurationSeconds = callDuration,
        onAnswerCall = { InCallManager.answer(call) },
        onSpeakText = if (ttsReady) {
            if (isVoiceCloneEnabled && !voiceId.isNullOrBlank()) {
                { text: String ->
                    val callIdStr = "call_${System.currentTimeMillis()}"
                    val contextSafe = context.applicationContext
                    coroutineScope.launch {
                        VoiceCloneTtsApi.synthesizeVoiceClone(
                            callId = callIdStr,
                            text = text,
                            voiceId = voiceId,
                            sourceType = "ai_response",
                            context = contextSafe
                        ).let { wavFile ->
                            if (wavFile != null && wavFile.exists()) {
                                android.util.Log.d("VoiceCloneTTS", "음성 클론 TTS 합성 성공")
                                withContext(Dispatchers.IO) { SherpaOnnxTtsManager.playWavFile(wavFile, audioManager) }
                            } else {
                                android.util.Log.w("VoiceCloneTTS", "음성 클론 TTS 합성 실패, 내장 TTS로 대체")
                                SherpaOnnxTtsManager.speak(text, audioManager)
                            }
                        }
                    }
                }
            } else {
                { text: String ->
                    SherpaOnnxTtsManager.speak(text, audioManager)
                }
            }
        } else null,
        isSpeakerOn = isSpeakerOn,
        onToggleSpeaker = { InCallManager.setSpeakerphone(!isSpeakerOn) },
        onEndCall = {
            InCallManager.disconnect(call)
            onFinish()
        },
        modifier = Modifier.fillMaxSize()
    )
}
