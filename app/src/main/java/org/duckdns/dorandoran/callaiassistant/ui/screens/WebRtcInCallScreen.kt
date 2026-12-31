package org.duckdns.dorandoran.callaiassistant.ui.screens

import androidx.compose.ui.unit.IntSize
import org.duckdns.dorandoran.callaiassistant.ui.components.NoticePadding
import org.duckdns.dorandoran.callaiassistant.ui.components.FoldableAiNotice
import androidx.compose.ui.layout.onSizeChanged
import org.duckdns.dorandoran.callaiassistant.ui.theme.tabletBubbleScale
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalTextStyle
import org.duckdns.dorandoran.callaiassistant.ui.components.WordWrapText
import org.duckdns.dorandoran.callaiassistant.ui.theme.readableWidth
import org.duckdns.dorandoran.callaiassistant.ui.theme.tabletCaptionScale
import org.duckdns.dorandoran.callaiassistant.ui.theme.TabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalTabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.components.CallPanes
import org.duckdns.dorandoran.callaiassistant.ui.theme.largeFontScale
import org.duckdns.dorandoran.callaiassistant.ui.theme.windowHeight
import androidx.compose.ui.unit.TextUnit
import org.duckdns.dorandoran.callaiassistant.ui.components.upwardPx
import org.duckdns.dorandoran.callaiassistant.ui.components.pullUp
import org.duckdns.dorandoran.callaiassistant.ui.components.fractionHeight
import org.duckdns.dorandoran.callaiassistant.ui.components.keyTextSize
import org.duckdns.dorandoran.callaiassistant.ui.components.keypadFit
import org.duckdns.dorandoran.callaiassistant.ui.components.KeypadFit
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.collectAsState
import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.navigation.NavController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors
import org.duckdns.dorandoran.callaiassistant.auth.AiNotice
import org.duckdns.dorandoran.callaiassistant.ui.components.AiNoticeBanner
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import org.duckdns.dorandoran.callaiassistant.SettingsStore
import org.duckdns.dorandoran.callaiassistant.tts.TtsManager
import org.duckdns.dorandoran.callaiassistant.tts.SherpaOnnxTtsManager
import org.duckdns.dorandoran.callaiassistant.stt.RemoteSttApi
import org.duckdns.dorandoran.callaiassistant.stt.TempWavFileFactory
import org.duckdns.dorandoran.callaiassistant.webrtc.CustomAudioDeviceModule
import org.duckdns.dorandoran.callaiassistant.ui.components.RemoteVoiceWaveMini
import org.duckdns.dorandoran.callaiassistant.ui.theme.CallaiassistantTheme
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcConnectionState
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcManager
import org.duckdns.dorandoran.callaiassistant.ui.viewmodel.CallViewModel
import org.duckdns.dorandoran.callaiassistant.ui.viewmodel.MessageOrigin
import org.duckdns.dorandoran.callaiassistant.util.ContactLookupUtil
import org.duckdns.dorandoran.callaiassistant.util.formatPhoneNumberByRule
import org.duckdns.dorandoran.callaiassistant.util.rememberContactsVersion
import androidx.lifecycle.viewmodel.compose.viewModel
import org.duckdns.dorandoran.callaiassistant.R
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneTtsApi
import java.io.File
// --- 파일 최상위에 선언: 말풍선 컴포저블 ---
@Composable
public fun MyMessageBubble(
    message: org.duckdns.dorandoran.callaiassistant.ui.viewmodel.ChatMessage,
    textScale: Float,
    textFontWeight: FontWeight = FontWeight.Normal
) {
    val bubbleShape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)
    val aiGradientBorder = Brush.horizontalGradient(
        colors = listOf(Color(0xFF8B7BFF), Color(0xFF66D1C5))
    )
    val isAiGeneratedMessage = message.origin == MessageOrigin.AI_SUGGESTION
    Box(
        modifier = Modifier
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .then(
                if (!isAiGeneratedMessage) {
                    Modifier.shadow(
                        elevation = 10.dp,
                        shape = bubbleShape,
                        ambientColor = Color.Black.copy(alpha = 0.40f),
                        spotColor = Color.Black.copy(alpha = 0.40f),
                        clip = false
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (isAiGeneratedMessage) {
                    Modifier.border(width = 1.5.dp, brush = aiGradientBorder, shape = bubbleShape)
                } else {
                    Modifier
                }
            )
            .clip(bubbleShape)
            .background(LocalAppColors.current.bubbleMine)
    ) {
        BubbleText(message.text, LocalAppColors.current.textBubble, textScale, textFontWeight)
    }
}

@Composable
public fun RemoteMessageBubble(
    message: org.duckdns.dorandoran.callaiassistant.ui.viewmodel.ChatMessage,
    textScale: Float,
    textFontWeight: FontWeight = FontWeight.Normal
) {
    androidx.compose.material3.Surface(
        color = LocalAppColors.current.bubbleRemote,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        modifier = Modifier
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .shadow(
                elevation = 10.dp,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                ambientColor = Color.Black.copy(alpha = 0.50f),
                spotColor = Color.Black.copy(alpha = 0.50f),
                clip = false
            )
    ) {
        BubbleText(message.text, LocalAppColors.current.textStrong, textScale, textFontWeight)
    }
}

@Composable
fun WebRtcInCallScreen(
    phoneNumber: String,
    connectionState: WebRtcConnectionState,
    callDurationSeconds: Long,
    logMessages: List<String> = emptyList(),
    onSendAiSuggestion: (String) -> Unit = {},
    onDirectMessageSent: (String) -> Unit = {},
    onEndCall: () -> Unit,
    onSpeakerphoneToggle: (Boolean) -> Unit = {},
    onLocalAudioTransmissionToggle: (Boolean) -> Unit = {},
    onDirectModeProximityActiveChanged: (Boolean) -> Unit = {},
    webRtcManager: WebRtcManager,
    enableIntroPromptPlayback: Boolean = true,
    navController: NavController? = null,
    modifier: Modifier = Modifier,
    viewModel: CallViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    isReconnecting: Boolean = webRtcManager.isReconnecting.collectAsState().value
) {
    val hasPlayedIntroPrompt by viewModel.introPromptPlayed.collectAsState()
    var selectedMode by remember { mutableStateOf(CallMode.DIRECT) }
    var callScreenState by remember { mutableStateOf(CallScreenState.MODE_SELECT) }
    var isDirectSpeakOverlayOpen by remember { mutableStateOf(false) }
    var isSendingMessage by remember { mutableStateOf(false) }
    var isTextModeNavigationInProgress by remember { mutableStateOf(false) }
    var isAiCorrectionSending by remember { mutableStateOf(false) }
    var aiCorrectionOverlayState by remember { mutableStateOf(AiCorrectionOverlayState.RECORDING) }
    var aiCorrectionProbeWavFile by remember { mutableStateOf<File?>(null) }
    var isAiCorrectionTranscribing by remember { mutableStateOf(false) }
    var showAutoAiCorrectionHint by remember { mutableStateOf(false) }
    val textModeLastMyBubble by viewModel.textModeLastMyBubble.collectAsState()
    val textModeLastRemoteBubble by viewModel.textModeLastRemoteBubble.collectAsState()
    val remoteAudioLevel by webRtcManager.remoteAudioLevel.collectAsState()
    val aiCorrectionDraftText by viewModel.aiCorrectionDraftText.collectAsState()
    val isAiCorrectionProcessing by viewModel.isAiCorrectionProcessing.collectAsState()
    val aiSuggestionTop1 by viewModel.aiSuggestionTop1.collectAsState()
    val aiSuggestionTop2 by viewModel.aiSuggestionTop2.collectAsState()
    val isRefreshingAiSuggestions by viewModel.isRefreshingAiSuggestions.collectAsState()
    val silenceIntervention by viewModel.silenceIntervention.collectAsState()
    val aiCorrectionAlert by viewModel.aiCorrectionAlert.collectAsState()
    val isRemoteSpeaking by webRtcManager.isRemoteSpeaking.collectAsState()
    val isAiCorrectionMode = selectedMode == CallMode.AI_CORRECTION
    val isVoiceConversationMode = selectedMode == CallMode.DIRECT || selectedMode == CallMode.AI_CORRECTION
    val isKeypadActive = callScreenState == CallScreenState.KEYPAD
    val shouldAvoidIme = callScreenState == CallScreenState.MODE_SELECT &&
            isVoiceConversationMode &&
            connectionState == WebRtcConnectionState.IN_CALL
    val coroutineScope = rememberCoroutineScope()
    var messageTts by remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    val context = LocalContext.current
    val contactsVersion = rememberContactsVersion(context)
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
    }
    var isSpeakerphoneOn by remember { mutableStateOf(audioManager.isSpeakerActive()) }
    var hasAppliedInitialSpeakerphoneOff by remember { mutableStateOf(false) }
    // 음성 클론 TTS 분기용 상태
    val authNotice by ApiClient.auth.notice.collectAsState()
    val aiNotice = if (isReconnecting) AiNotice.RECONNECTING else authNotice
    val voiceId = remember { org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneStore.getVoiceId(context) }
    val isVoiceCloneEnabled = remember { org.duckdns.dorandoran.callaiassistant.SettingsStore.isVoiceCloneEnabled(context) }
    val introPromptEnabled = SettingsStore.isCallIntroPromptEnabled(context)
    var isSilenceInterventionTtsEnabled by remember {
        mutableStateOf(SettingsStore.isSilenceInterventionTtsEnabled(context))
    }
    var isComprehensionAutoAiCorrectionEnabled by remember {
        mutableStateOf(SettingsStore.isComprehensionAutoAiCorrectionEnabled(context))
    }
    val introPromptStyle = SettingsStore.getCallIntroPromptStyle(context)
    val introPromptCustom = SettingsStore.getCallIntroPromptCustom(context)
    val introPromptText = when (introPromptStyle) {
        "custom" -> introPromptCustom.ifBlank { "안녕하세요. 문자로 입력한 내용을 음성으로 안내해 드릴게요." }
        "basic" -> "안녕하세요, 원활한 소통을 위해 AI 음성 변환 서비스를 이용중입니다. 제 말이 조금 늦더라도 양해 부탁드립니다."
        "situation" -> "안녕하세요. 청각/언어의 어려움으로 텍스트를 음성으로 변환하여 대화하고 있습니다. 천천히 말씀해 주시면 감사하겠습니다."
        "assistant" -> "안녕하세요. 지금은 AI 통화 비서가 대화를 돕고 있습니다. 문자로 입력한 내용을 음성으로 전달해 드릴게요."
        else -> "안녕하세요, 원활한 소통을 위해 AI 음성 변환 서비스를 이용중입니다. 제 말이 조금 늦더라도 양해 부탁드립니다."
    }
    val currentSuggestions = listOf(aiSuggestionTop1, aiSuggestionTop2)
    val displayInfo by androidx.compose.runtime.produceState(
        initialValue = ContactLookupUtil.DisplayInfo(
            primary = if (phoneNumber.isNotBlank()) formatPhoneNumber(phoneNumber) else "상대방",
            secondary = ""
        ),
        key1 = phoneNumber,
        key2 = contactsVersion
    ) {
        value = ContactLookupUtil.resolveDisplayInfo(context, phoneNumber)
    }
    val displayNumber = displayInfo.primary
    val lastRemoteTypedMessageText = textModeLastRemoteBubble.ifBlank { "상대방 대화가 없습니다" }
    val directSpeakPlaceholderText = "직접 말씀하시거나\n위의 추천 답변을 선택하세요"
    val textScale = remember { SettingsStore.getCallTextScale(context) }
    val settingPhoneNumber = remember {
        SettingsStore.getMyPhoneNumber(context).ifBlank { SettingsStore.DEFAULT_MY_PHONE_NUMBER }
    }
    val colors = LocalAppColors.current
    val backgroundColor = colors.callBackground
    val cardColor = colors.panel
    val secondaryTextColor = colors.textCallInfo
    val primaryBlue = colors.accentCall
    val controlIconColor = colors.iconControl
    val toneGenerator = remember { ToneGenerator(AudioManager.STREAM_DTMF, 80) }

    DisposableEffect(webRtcManager) {
        webRtcManager.setTextCallModeActive(false)
        onDispose {
            webRtcManager.setTextCallModeActive(false)
        }
    }

    fun syncSpeakerphoneUiState() {
        isSpeakerphoneOn = audioManager.isSpeakerActive()
    }

    fun clearAiCorrectionProbeWav() {
        aiCorrectionProbeWavFile?.let { file ->
            if (file.exists() && !file.delete()) {
                file.deleteOnExit()
            }
        }
        aiCorrectionProbeWavFile = null
    }

    fun prepareAiCorrectionProbeWav() {
        clearAiCorrectionProbeWav()
        aiCorrectionProbeWavFile = try {
            TempWavFileFactory.createToneWav(context.cacheDir).also {
                Log.d("WebRtcInCallScreen", "AI correction probe wav prepared: ${it.absolutePath}")
            }
        } catch (e: Exception) {
            Log.w("WebRtcInCallScreen", "AI correction probe wav prepare failed: ${e.message}")
            null
        }
    }

    fun openSpeakOverlay() {
        isDirectSpeakOverlayOpen = true
        if (isAiCorrectionMode) {
            aiCorrectionOverlayState = AiCorrectionOverlayState.RECORDING
            isAiCorrectionSending = false
            viewModel.clearAiCorrectionDraft()
            viewModel.startAiCorrectionRecording()
            onLocalAudioTransmissionToggle(false)
            prepareAiCorrectionProbeWav()
        }
    }

    fun closeSpeakOverlay(restoreDirectMode: Boolean = false) {
        isDirectSpeakOverlayOpen = false
        val wasAiCorrectionMode = selectedMode == CallMode.AI_CORRECTION
        if (wasAiCorrectionMode) {
            viewModel.stopAiCorrectionRecording()
            onLocalAudioTransmissionToggle(true)
        }
        if (restoreDirectMode && wasAiCorrectionMode) {
            selectedMode = CallMode.DIRECT
        }
    }

    fun enterAiCorrectionOverlayFresh() {
        selectedMode = CallMode.AI_CORRECTION
        isDirectSpeakOverlayOpen = true
        aiCorrectionOverlayState = AiCorrectionOverlayState.RECORDING
        isAiCorrectionSending = false
        viewModel.stopAiCorrectionRecording()
        viewModel.clearAiCorrectionDraft()
        viewModel.startAiCorrectionRecording()
        onLocalAudioTransmissionToggle(false)
        prepareAiCorrectionProbeWav()
    }

    fun speakTextWithTts(
        textToSend: String,
        sourceType: String = "ai_response",
        onDone: () -> Unit
    ) {
        if (isVoiceCloneEnabled && !voiceId.isNullOrBlank()) {
            val callIdStr = "call_${System.currentTimeMillis()}"
            val contextSafe = context.applicationContext
            val audioManagerSafe = audioManager
            coroutineScope.launch {
                val wavFile = VoiceCloneTtsApi.synthesizeVoiceClone(
                    callId = callIdStr,
                    text = textToSend,
                    voiceId = voiceId,
                    sourceType = sourceType,
                    context = contextSafe
                )
                if (wavFile != null && wavFile.exists()) {
                    android.util.Log.d("VoiceCloneTTS", "[WebRtcInCallScreen] 음성 클론 TTS 합성 성공")
                    withContext(Dispatchers.IO) { SherpaOnnxTtsManager.playWavFile(wavFile, audioManagerSafe) }
                    onDone()
                } else {
                    android.util.Log.w("VoiceCloneTTS", "[WebRtcInCallScreen] 음성 클론 TTS 합성 실패, 내장 TTS로 대체")
                    messageTts = TtsManager.initializeForCall(
                        context = contextSafe,
                        onReady = { tts ->
                            messageTts = tts
                            TtsManager.speak(
                                tts = tts,
                                text = textToSend,
                                audioManager = audioManagerSafe,
                                onDone = onDone
                            )
                        }
                    )
                }
            }
        } else {
            messageTts = TtsManager.initializeForCall(
                context = context,
                onReady = { tts ->
                    messageTts = tts
                    TtsManager.speak(
                        tts = tts,
                        text = textToSend,
                        audioManager = audioManager,
                        onDone = onDone
                    )
                }
            )
        }
    }

    fun sendDirectSuggestionNow(text: String) {
        val textToSend = text.trim()
        if (textToSend.isBlank() || isSendingMessage || isRefreshingAiSuggestions) return
        isSendingMessage = true
        onSendAiSuggestion(textToSend)
        onDirectMessageSent(textToSend)
        speakTextWithTts(textToSend) {
            isSendingMessage = false
        }
    }

    LaunchedEffect(Unit) {
        syncSpeakerphoneUiState()
    }

    LaunchedEffect(connectionState) {
        if (connectionState == WebRtcConnectionState.IN_CALL && !hasAppliedInitialSpeakerphoneOff) {
            isSpeakerphoneOn = false
            onSpeakerphoneToggle(false)
            hasAppliedInitialSpeakerphoneOff = true
        } else if (connectionState == WebRtcConnectionState.DISCONNECTED) {
            hasAppliedInitialSpeakerphoneOff = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                syncSpeakerphoneUiState()
                isTextModeNavigationInProgress = false
                isSilenceInterventionTtsEnabled = SettingsStore.isSilenceInterventionTtsEnabled(context)
                isComprehensionAutoAiCorrectionEnabled = SettingsStore.isComprehensionAutoAiCorrectionEnabled(context)
                if (selectedMode == CallMode.TEXT) {
                    // 텍스트 통화 화면에서 돌아오면 직접 말하기 모드로 복원
                    selectedMode = CallMode.DIRECT
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // 통화가 완전히 끝났을 때만 TTS 정리 및 안내 멘트 재생
    // 안내 멘트는 최초 통화 시작 시에만 재생, 직접 말하기 모드 복귀 시에는 재생하지 않음
    LaunchedEffect(hasPlayedIntroPrompt, connectionState) {
        if (connectionState == WebRtcConnectionState.DISCONNECTED) {
            Log.d("WebRtcInCallScreen", "Connection state DISCONNECTED - shutting down TTS")
            TtsManager.shutdown(messageTts)
            messageTts = null
            SherpaOnnxTtsManager.shutdown()
            viewModel.resetIntroPromptPlayed()
        } else if (
            connectionState == WebRtcConnectionState.IN_CALL &&
            !hasPlayedIntroPrompt &&
            introPromptEnabled &&
            enableIntroPromptPlayback
        ) {
            viewModel.markIntroPromptPlayed()
            // 통화 시작 안내 멘트도 내 발화 말풍선으로 기록
            if (introPromptText.isNotBlank()) {
                viewModel.sendMessage(introPromptText)
            }
            if (isVoiceCloneEnabled && !voiceId.isNullOrBlank()) {
                // 음성 클론 TTS 분기
                val callIdStr = "call_${System.currentTimeMillis()}"
                val contextSafe = context.applicationContext
                val audioManagerSafe = audioManager
                coroutineScope.launch {
                    val wavFile = VoiceCloneTtsApi.synthesizeVoiceClone(
                        callId = callIdStr,
                        text = introPromptText,
                        voiceId = voiceId,
                        // sourceType = "intro_prompt",
                        sourceType = "ai_response",
                        context = contextSafe
                    )
                    if (wavFile != null && wavFile.exists()) {
                        android.util.Log.d("VoiceCloneTTS", "[WebRtcInCallScreen] 안내멘트 음성 클론 TTS 합성 성공")
                        withContext(Dispatchers.IO) { SherpaOnnxTtsManager.playWavFile(wavFile, audioManagerSafe) }
                    } else {
                        android.util.Log.w("VoiceCloneTTS", "[WebRtcInCallScreen] 안내멘트 음성 클론 TTS 합성 실패, 내장 TTS로 대체")
                        messageTts = TtsManager.initializeForCall(
                            context = contextSafe,
                            onReady = { tts ->
                                messageTts = tts
                                TtsManager.speak(
                                    tts = tts,
                                    text = introPromptText,
                                    audioManager = audioManagerSafe,
                                )
                            }
                        )
                    }
                }
            } else {
                // 내장 TTS 분기
                messageTts = TtsManager.initializeForCall(
                    context = context,
                    onReady = { tts ->
                        messageTts = tts
                        TtsManager.speak(
                            tts = tts,
                            text = introPromptText,
                            audioManager = audioManager
                        )
                    }
                )
            }
        }
    }

    LaunchedEffect(connectionState) {
        if (connectionState != WebRtcConnectionState.IN_CALL && isDirectSpeakOverlayOpen) {
            closeSpeakOverlay()
        }
    }

    LaunchedEffect(aiCorrectionAlert) {
        if (aiCorrectionAlert) {
            if (!isComprehensionAutoAiCorrectionEnabled) {
                viewModel.consumeComprehensionAlert()
                return@LaunchedEffect
            }
            if (selectedMode != CallMode.DIRECT) {
                viewModel.consumeComprehensionAlert()
                return@LaunchedEffect
            }
            if (connectionState == WebRtcConnectionState.IN_CALL) {
                callScreenState = CallScreenState.MODE_SELECT
                enterAiCorrectionOverlayFresh()
                showAutoAiCorrectionHint = true
            }
            viewModel.consumeComprehensionAlert()
        }
    }

    LaunchedEffect(showAutoAiCorrectionHint) {
        if (!showAutoAiCorrectionHint) return@LaunchedEffect
        delay(2200)
        showAutoAiCorrectionHint = false
    }

    LaunchedEffect(silenceIntervention.eventId, connectionState, isSilenceInterventionTtsEnabled, isRemoteSpeaking) {
        if (!silenceIntervention.visible || silenceIntervention.eventId <= 0L) return@LaunchedEffect
        if (!isSilenceInterventionTtsEnabled) {
            viewModel.dismissSilenceIntervention()
            return@LaunchedEffect
        }
        if (isRemoteSpeaking) {
            viewModel.dismissSilenceIntervention()
            return@LaunchedEffect
        }
        if (connectionState != WebRtcConnectionState.IN_CALL) {
            // 통화 시작 전(또는 종료 후)에는 개입 TTS를 재생하지 않는다.
            viewModel.dismissSilenceIntervention()
            return@LaunchedEffect
        }
        val text = silenceIntervention.interventionText.ifBlank { "잠시만요" }
        try {
            webRtcManager.markInterventionPlaybackStarted()
            viewModel.sendMessage(
                text,
                origin = org.duckdns.dorandoran.callaiassistant.ui.viewmodel.MessageOrigin.SILENCE_INTERVENTION
            )
            speakTextWithTts(
                textToSend = text,
                sourceType = "crisis_intervention"
            ) {
                webRtcManager.markInterventionPlaybackFinished()
            }
            delay(8000)
        } finally {
            // Ensure stale intervention UI does not remain when this effect is cancelled
            // (e.g., screen navigation / recomposition lifecycle changes).
            webRtcManager.markInterventionPlaybackFinished()
            viewModel.dismissSilenceIntervention()
        }
    }

    LaunchedEffect(selectedMode) {
        if (selectedMode != CallMode.AI_CORRECTION) {
            viewModel.stopAiCorrectionRecording()
            aiCorrectionOverlayState = AiCorrectionOverlayState.RECORDING
            isAiCorrectionSending = false
            isAiCorrectionTranscribing = false
            clearAiCorrectionProbeWav()
            if (isDirectSpeakOverlayOpen) {
                isDirectSpeakOverlayOpen = false
            }
            onLocalAudioTransmissionToggle(true)
        }
    }

    LaunchedEffect(selectedMode, connectionState) {
        val shouldEnableProximity = selectedMode == CallMode.DIRECT &&
            connectionState == WebRtcConnectionState.IN_CALL
        onDirectModeProximityActiveChanged(shouldEnableProximity)
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopAiCorrectionRecording()
            clearAiCorrectionProbeWav()
            onLocalAudioTransmissionToggle(true)
            onDirectModeProximityActiveChanged(false)
            viewModel.dismissSilenceIntervention()
        }
    }

    BackHandler(enabled = callScreenState == CallScreenState.KEYPAD) {
        callScreenState = CallScreenState.MODE_SELECT
    }

    BackHandler(enabled = callScreenState == CallScreenState.MODE_SELECT && selectedMode == CallMode.TEXT) {
        selectedMode = CallMode.DIRECT
        navController?.popBackStack()
    }

    val tablet = LocalTabletLayout.current
    val isSideBySide = tablet == TabletLayout.SIDE_BY_SIDE
    val captionTextScale = textScale * LocalDensity.current.tabletCaptionScale(tablet)

    // 안내와 자막이 함께 들어가지 않으면 자막을 남기고 안내를 줄인다. 조금 모자라면 여백만, 많이 모자라면 한 줄로 접는다.
    var captionArea by remember { mutableStateOf(IntSize.Zero) }
    var captionHeight by remember { mutableStateOf(0) }
    var secondaryNumberHeight by remember { mutableStateOf(0) }
    var noticeHeight by remember(aiNotice, captionArea.width, textScale) { mutableStateOf(0) }
    val noticeLayoutDensity = LocalDensity.current
    val noticeOverflow = with(noticeLayoutDensity) {
        val gap = if (tablet == TabletLayout.NONE) 0 else 16.dp.roundToPx()
        if (aiNotice == null || noticeHeight == 0) 0 else noticeHeight + gap + captionHeight - captionArea.height
    }
    val noticeSqueezeLimit = with(noticeLayoutDensity) { 4.dp.roundToPx() }
    val isNoticeFolded = noticeOverflow > 2 * noticeSqueezeLimit
    val noticeSqueeze = if (isNoticeFolded) 0 else (noticeOverflow.coerceAtLeast(0) + 1) / 2
    // 접어도 자막을 가리면, 위의 큰 글자와 같은 번호를 한 번 더 적은 줄 대신 보인다.
    val isNoticeInHeader = isNoticeFolded && !viewModel.isNoticeOpened && displayNumber == formatPhoneNumber(phoneNumber) &&
        with(noticeLayoutDensity) { (if (tablet == TabletLayout.NONE) 26.dp else 34.dp).roundToPx() } + captionHeight > captionArea.height

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {
        CallPanes(
            sideBySide = isSideBySide,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            header = {
            // 분할 화면처럼 아주 낮으면 아래 버튼이 먼저 보이도록 머리말을 줄여 스크롤한다.
            val screenHeight = windowHeight()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (screenHeight < 480.dp) {
                            Modifier
                                .heightIn(max = screenHeight * 0.25f)
                                .verticalScroll(rememberScrollState())
                        } else {
                            Modifier
                        }
                    )
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = if (isReconnecting) "T.mate 연결 중" else when (connectionState) {
                        WebRtcConnectionState.DISCONNECTED -> "통화 종료"
                        WebRtcConnectionState.CONNECTED -> "T.mate 연결 중"
                        WebRtcConnectionState.IN_CALL -> "통화 시간 ${formatDuration(callDurationSeconds)}"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp * textScale,
                        fontWeight = FontWeight.Medium
                    ),
                    color = secondaryTextColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    RemoteVoiceWaveMini(
                        level = remoteAudioLevel,
                        modifier = Modifier.size(width = 20.dp, height = 18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    // 전화번호는 줄이 나뉘지 않게 하고, 좁으면 글자를 줄인다.
                    val isNumber = displayNumber.none { it.isLetter() }
                    val isLargeFont = LocalDensity.current.largeFontScale > 1f
                    Text(
                        text = displayNumber,
                        maxLines = when {
                            isNumber -> 1
                            isLargeFont -> 2
                            else -> Int.MAX_VALUE
                        },
                        autoSize = if (isNumber || isLargeFont) {
                            TextAutoSize.StepBased(minFontSize = 15.sp, maxFontSize = 30.sp * textScale)
                        } else {
                            null
                        },
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 30.sp * textScale,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                val headerNotice = aiNotice.takeIf { isNoticeInHeader }
                if (headerNotice != null) {
                    // 번호 줄과 높이가 달라지면 자막 자리가 바뀌어 접힘과 펼침이 되풀이된다. 아래는 자막 칸이라 누르는 영역은 위로 넓힌다.
                    Box(
                        modifier = Modifier.fillMaxWidth().height(with(LocalDensity.current) { secondaryNumberHeight.toDp() }),
                        contentAlignment = Alignment.Center
                    ) {
                        FoldableAiNotice(
                            notice = headerNotice,
                            textScale = textScale,
                            isOpened = false,
                            onOpenedChange = { viewModel.isNoticeOpened = it },
                            modifier = Modifier.wrapContentHeight(unbounded = true),
                            touchesUpward = true
                        )
                    }
                } else {
                    Text(
                        text = formatPhoneNumber(phoneNumber),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 15.sp * textScale
                        ),
                        color = secondaryTextColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().onSizeChanged { secondaryNumberHeight = it.height }
                    )
                }

            }
            },
            caption = {
            when (callScreenState) {
                CallScreenState.MODE_SELECT -> {
                    if (isVoiceConversationMode && connectionState == WebRtcConnectionState.IN_CALL) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = if (tablet == TabletLayout.NONE) 24.dp else 40.dp)
                                .onSizeChanged { captionArea = it },
                            contentAlignment = Alignment.Center
                        ) {
                            if (silenceIntervention.visible && isSilenceInterventionTtsEnabled && !isRemoteSpeaking) {
                                CrisisInterventionPanel(
                                    remoteText = lastRemoteTypedMessageText,
                                    interventionText = silenceIntervention.interventionText.ifBlank { "잠시만요" },
                                    textScale = captionTextScale
                                )
                            } else {
                                val captionScroll = rememberScrollState()
                                // 안내를 펼치면 안내부터 보이고, 새 자막이 오면 다시 자막을 따라간다.
                                val captionWhenOpened = remember(viewModel.isNoticeOpened) { lastRemoteTypedMessageText }
                                val showsNoticeFirst = isNoticeFolded && viewModel.isNoticeOpened && captionWhenOpened == lastRemoteTypedMessageText
                                LaunchedEffect(lastRemoteTypedMessageText, captionScroll.maxValue, showsNoticeFirst) {
                                    captionScroll.scrollTo(if (showsNoticeFirst) 0 else captionScroll.maxValue)
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .wrapContentHeight()
                                        .verticalScroll(captionScroll),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    aiNotice?.let {
                                        when {
                                            isNoticeInHeader -> Unit
                                            isNoticeFolded -> {
                                                FoldableAiNotice(
                                                    notice = it,
                                                    textScale = textScale,
                                                    isOpened = viewModel.isNoticeOpened,
                                                    onOpenedChange = { opened -> viewModel.isNoticeOpened = opened }
                                                )
                                                if (tablet != TabletLayout.NONE) Spacer(modifier = Modifier.height(8.dp))
                                            }
                                            else -> {
                                                AiNoticeBanner(
                                                    notice = it,
                                                    textScale = textScale,
                                                    modifier = Modifier.onSizeChanged { size -> noticeHeight = size.height + 2 * noticeSqueeze },
                                                    verticalPadding = with(LocalDensity.current) { NoticePadding - noticeSqueeze.toDp() }
                                                )
                                                if (tablet != TabletLayout.NONE) Spacer(modifier = Modifier.height(16.dp))
                                            }
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxWidth().onSizeChanged { captionHeight = it.height },
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                    // 한 줄일 때의 줄 높이로는 여러 줄 자막의 글자가 서로 붙는다.
                                    var isCaptionWrapped by remember { mutableStateOf(false) }
                                    WordWrapText(
                                        text = lastRemoteTypedMessageText,
                                        onTextLayout = { isCaptionWrapped = it.lineCount > 1 },
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = (MaterialTheme.typography.bodyMedium.fontSize.value * captionTextScale * 1.4f).sp,
                                            lineHeight = captionLineHeight(captionTextScale) * (if (isCaptionWrapped) 1.3f else 1f),
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center
                                        ),
                                        color = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (showAutoAiCorrectionHint) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(colors.modeHint)
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    painter = painterResource(id = R.drawable.ic_shining_ai),
                                                    contentDescription = null,
                                                    tint = Color.Unspecified,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = "원활한 소통을 위해 AI 보정 모드로 전환했습니다",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontSize = 12.sp * textScale,
                                                        fontWeight = FontWeight.Medium
                                                    ),
                                                    color = colors.textMuted,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                    }
                                    }
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.fillMaxSize())
                    }
                }
                CallScreenState.KEYPAD -> {
                    Spacer(modifier = Modifier.fillMaxSize())
                }
            }
            },
            panel = {
            val density = LocalDensity.current
            // 스피커, 종료, 키패드 버튼 줄과 판 안쪽 여백이 차지하는 높이
            val controlsHeight = with(density) { maxOf(60.dp, 41.dp + 16.sp.toDp()) }
            val panelInset = 44.dp + with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
            // 세로가 긴 태블릿에서는 판을 필요한 높이만 쓰고 나머지를 자막에 준다.
            val tabletPanelHeight = 540.dp * density.fontScale.coerceIn(1f, 1.2f)
            val panelShape = if (isSideBySide) {
                RoundedCornerShape(topStart = 43.dp, bottomStart = 43.dp)
            } else {
                RoundedCornerShape(topStart = 43.dp, topEnd = 43.dp)
            }
            val showsCaption = isVoiceConversationMode && connectionState == WebRtcConnectionState.IN_CALL
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (isSideBySide) {
                            Modifier.fillMaxHeight()
                        } else if (callScreenState == CallScreenState.KEYPAD) {
                            Modifier.fractionHeight(
                                fraction = if (tablet == TabletLayout.NONE) 0.75f else 0f,
                                minHeight = panelInset + controlsHeight + KeypadFit.Default.height +
                                    if (tablet == TabletLayout.NONE) 12.dp else 44.dp,
                                reserve = 8.dp
                            )
                        } else {
                            // 자막은 화면이 낮아도 두 줄은 보이게 한다.
                            Modifier.fractionHeight(
                                // 화면을 줄여 글자가 상대적으로 커지면 판 안의 빈 간격을 줄여 자막 자리를 늘린다.
                                fraction = when {
                                    tablet != TabletLayout.NONE -> 0f
                                    density.fontScale == 1f || density.largeFontScale > 1f -> 0.825f
                                    windowHeight() < 860.dp -> 0.8f
                                    else -> 0.78f
                                },
                                minHeight = if (tablet != TabletLayout.NONE) tabletPanelHeight else panelInset + controlsHeight + 27.dp +
                                    with(density) { if (largeFontScale > 1f) maxOf(48.3.dp, 44.sp.toDp()) else 48.3.dp },
                                reserve = if (showsCaption) {
                                    with(density) {
                                    // 태블릿에서는 여러 줄 자막이 세 줄까지 보이게 하고 판 안을 스크롤한다.
                                    val lines = if (tablet == TabletLayout.NONE) 2f else 3 * 1.3f
                                    (captionLineHeight(captionTextScale) * lines).toDp()
                                    }
                                } else {
                                    0.dp
                                }
                            )
                        }
                    )
                    .navigationBarsPadding()
                    .then(if (shouldAvoidIme) Modifier.imePadding() else Modifier)
                    .shadow(
                        elevation = 20.dp,
                        shape = panelShape,
                        ambientColor = Color.Black.copy(alpha = 0.15f),
                        spotColor = Color.Black.copy(alpha = 0.18f),
                        clip = false
                    )
                    .clip(panelShape)
                    .background(cardColor)
                    .then(if (tablet == TabletLayout.NONE) Modifier else Modifier.readableWidth())
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        // 아래 버튼 줄은 위로 올려 그리므로 그만큼 비워 둔다.
                        .padding(bottom = 8.dp)
                        .offset(y = 1.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (callScreenState == CallScreenState.MODE_SELECT) {
                        if (connectionState == WebRtcConnectionState.IN_CALL && isVoiceConversationMode) {
                            val isCorrectionOpen = isAiCorrectionMode && isDirectSpeakOverlayOpen
                            // 높이가 모자라면 모드 버튼과 통화 버튼은 두고 이 부분만 스크롤한다.
                            BoxWithConstraints(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .pullUp(if (isCorrectionOpen) 0.dp else 12.dp)
                            ) {
                                val correctionBoxHeight = (maxHeight - 60.dp - with(density) { maxOf(48.dp, 20.sp.toDp() + 16.dp) })
                                    .coerceIn(120.dp * density.largeFontScale.coerceIn(1f, 1.6f), 260.dp)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (isCorrectionOpen) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            IconButton(
                                                onClick = { closeSpeakOverlay(restoreDirectMode = true) }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = "닫기",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(correctionBoxHeight)
                                                .clip(RoundedCornerShape(18.dp))
                                                .background(colors.box)
                                                .border(
                                                    width = 1.dp,
                                                    color = colors.boxBorder,
                                                    shape = RoundedCornerShape(18.dp)
                                                )
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalArrangement = Arrangement.Top
                                        ) {
                                            if (aiCorrectionDraftText.isNotBlank()) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_lucide_mic),
                                                        contentDescription = "마이크",
                                                        tint = colors.textGuide,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = if (aiCorrectionOverlayState != AiCorrectionOverlayState.RECORDING) {
                                                            "보정된 문장을 확인해주세요"
                                                        } else {
                                                            "지금 이렇게 말하고 있어요"
                                                        },
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = colors.textGuide
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(14.dp))
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .weight(1f),
                                                contentAlignment = if (aiCorrectionDraftText.isBlank()) {
                                                    Alignment.Center
                                                } else {
                                                    Alignment.CenterStart
                                                }
                                            ) {
                                                if (aiCorrectionDraftText.isBlank()) {
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        verticalArrangement = Arrangement.Center
                                                    ) {
                                                        Icon(
                                                            painter = painterResource(id = R.drawable.ic_lucide_mic),
                                                            contentDescription = "마이크",
                                                            tint = colors.iconPlaceholder,
                                                            modifier = Modifier.size(24.dp)
                                                        )
                                                        Spacer(modifier = Modifier.height(8.dp))
                                                        Text(
                                                            text = "말씀하시면\n여기에 표시됩니다",
                                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                                fontSize = MaterialTheme.typography.bodyLarge.fontSize * textScale * 1.15f,
                                                                fontWeight = FontWeight.Medium
                                                            ),
                                                            color = colors.textPlaceholder,
                                                            textAlign = TextAlign.Center
                                                        )
                                                    }
                                                } else {
                                                    val draftScroll = rememberScrollState()
                                                    LaunchedEffect(aiCorrectionDraftText, draftScroll.maxValue) {
                                                        draftScroll.scrollTo(draftScroll.maxValue)
                                                    }
                                                    Text(
                                                        text = aiCorrectionDraftText,
                                                        modifier = Modifier.verticalScroll(draftScroll),
                                                        style = MaterialTheme.typography.bodyLarge.copy(
                                                            fontSize = MaterialTheme.typography.bodyLarge.fontSize * textScale * 1.4f,
                                                            fontWeight = FontWeight.SemiBold
                                                        ),
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(12.dp))

                                        when (aiCorrectionOverlayState) {
                                            AiCorrectionOverlayState.RECORDING -> {
                                                val startCorrectionEnabled =
                                                    aiCorrectionDraftText.isNotBlank() &&
                                                            !isAiCorrectionProcessing &&
                                                            !isAiCorrectionTranscribing
                                                val startCorrectionButtonBrush = if (startCorrectionEnabled) {
                                                    Brush.horizontalGradient(
                                                        colors = listOf(
                                                            colors.correctionStart,
                                                            colors.correctionMiddle,
                                                            colors.correctionEnd
                                                        )
                                                    )
                                                } else {
                                                    val disabled = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                                                    Brush.horizontalGradient(colors = listOf(disabled, disabled))
                                                }

                                                Button(
                                                    onClick = {
                                                        val rawText = aiCorrectionDraftText
                                                        if (rawText.isBlank() || isAiCorrectionProcessing || isAiCorrectionTranscribing) return@Button
                                                        viewModel.stopAiCorrectionRecording()
                                                        isAiCorrectionTranscribing = true
                                                        coroutineScope.launch {
                                                            val probeText = try {
                                                                val probeFile = aiCorrectionProbeWavFile
                                                                if (probeFile != null && probeFile.exists()) {
                                                                    RemoteSttApi.recognize(probeFile).orEmpty()
                                                                } else {
                                                                    ""
                                                                }
                                                            } catch (e: Exception) {
                                                                Log.w("WebRtcInCallScreen", "Whisper transcribe failed: ${e.message}")
                                                                ""
                                                            } finally {
                                                                clearAiCorrectionProbeWav()
                                                            }
                                                            val textForCorrection = probeText.trim().ifBlank { rawText.trim() }
                                                            viewModel.requestAiCorrection(
                                                                rawText = textForCorrection,
                                                                phoneNumber = settingPhoneNumber
                                                            ) { _ ->
                                                                isAiCorrectionTranscribing = false
                                                                aiCorrectionOverlayState = AiCorrectionOverlayState.READY_TO_SEND
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(startCorrectionButtonBrush),
                                                    shape = RoundedCornerShape(12.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = Color.Transparent,
                                                        contentColor = Color.White,
                                                        disabledContainerColor = Color.Transparent,
                                                        disabledContentColor = Color.White
                                                    ),
                                                    enabled = startCorrectionEnabled
                                                ) {
                                                    Text(
                                                        when {
                                                            isAiCorrectionTranscribing -> "음성 분석 중..."
                                                            isAiCorrectionProcessing -> "AI 보정 중..."
                                                            else -> "보정 시작"
                                                        }
                                                    )
                                                }
                                            }
                                            AiCorrectionOverlayState.READY_TO_SEND -> {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            onLocalAudioTransmissionToggle(false)
                                                            viewModel.clearAiCorrectionDraft()
                                                            viewModel.startAiCorrectionRecording()
                                                            isAiCorrectionTranscribing = false
                                                            prepareAiCorrectionProbeWav()
                                                            aiCorrectionOverlayState = AiCorrectionOverlayState.RECORDING
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                        shape = RoundedCornerShape(12.dp)
                                                    ) {
                                                        Text("다시 말하기")
                                                    }
                                                    Button(
                                                        onClick = {
                                                            val textToSend = aiCorrectionDraftText.trim()
                                                            if (textToSend.isBlank() || isAiCorrectionSending) return@Button
                                                            isAiCorrectionSending = true
                                                            onLocalAudioTransmissionToggle(true)
                                                            viewModel.sendMessage(
                                                                textToSend,
                                                                origin = org.duckdns.dorandoran.callaiassistant.ui.viewmodel.MessageOrigin.TEXT_MODE
                                                            )
                                                            speakTextWithTts(textToSend) {
                                                                isAiCorrectionSending = false
                                                                aiCorrectionOverlayState = AiCorrectionOverlayState.SENT
                                                            }
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                        shape = RoundedCornerShape(12.dp),
                                                        colors = ButtonDefaults.buttonColors(
                                                            containerColor = primaryBlue,
                                                            contentColor = Color.White
                                                        ),
                                                        enabled = aiCorrectionDraftText.isNotBlank() && !isAiCorrectionSending
                                                    ) {
                                                        Text(if (isAiCorrectionSending) "전송 중..." else "보내기")
                                                    }
                                                }
                                            }
                                            AiCorrectionOverlayState.SENT -> {
                                                OutlinedButton(
                                                    onClick = {
                                                        onLocalAudioTransmissionToggle(false)
                                                        viewModel.clearAiCorrectionDraft()
                                                        viewModel.startAiCorrectionRecording()
                                                        isAiCorrectionTranscribing = false
                                                        prepareAiCorrectionProbeWav()
                                                        aiCorrectionOverlayState = AiCorrectionOverlayState.RECORDING
                                                    },
                                                    modifier = Modifier.fillMaxWidth(),
                                                    shape = RoundedCornerShape(12.dp)
                                                ) {
                                                    Text("다시 말하기")
                                                }
                                            }
                                        }
                                    } else {
                                        Column {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(start = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_idea),
                                                        contentDescription = "AI 추천",
                                                        tint = Color.Unspecified,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = "AI 추천 답변",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = colors.textSuggestion
                                                    )
                                                }
                                                val refreshInfiniteTransition = rememberInfiniteTransition(label = "refresh_rotation")
                                                val refreshRotationAngle by refreshInfiniteTransition.animateFloat(
                                                    initialValue = 0f,
                                                    targetValue = -360f,
                                                    animationSpec = infiniteRepeatable(
                                                        animation = tween(durationMillis = 800, easing = LinearEasing),
                                                        repeatMode = RepeatMode.Restart
                                                    ),
                                                    label = "refresh_angle"
                                                )
                                                IconButton(
                                                    enabled = !isRefreshingAiSuggestions,
                                                    onClick = {
                                                        viewModel.refreshAiSuggestions()
                                                    }
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_redirect_refresh),
                                                        contentDescription = "추천 새로고침",
                                                        tint = secondaryTextColor,
                                                        modifier = Modifier.rotate(
                                                            if (isRefreshingAiSuggestions) refreshRotationAngle else 0f
                                                        )
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(3.dp))

                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                val suggestionBorderBrush = Brush.horizontalGradient(
                                                    colors = listOf(
                                                        Color(0xFF8B79F6),
                                                        Color(0xFF7B8CF8),
                                                        Color(0xFF6BA3F8),
                                                        Color(0xFF67BCCF),
                                                        Color(0xFF7ADFD0)
                                                    )
                                                )
                                                currentSuggestions.forEach { suggestion ->
                                                    OutlinedButton(
                                                        onClick = {
                                                            if (isRefreshingAiSuggestions || suggestion.isBlank()) return@OutlinedButton
                                                            sendDirectSuggestionNow(suggestion)
                                                        },
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .defaultMinSize(minHeight = 46.2.dp),
                                                        shape = RoundedCornerShape(20.dp),
                                                        enabled = !isRefreshingAiSuggestions && suggestion.isNotBlank(),
                                                        border = BorderStroke(
                                                            width = 2.dp,
                                                            brush = suggestionBorderBrush
                                                        ),
                                                        colors = ButtonDefaults.outlinedButtonColors(
                                                            containerColor = if (isRefreshingAiSuggestions) {
                                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                                            } else {
                                                                Color.Transparent
                                                            },
                                                            contentColor = if (isRefreshingAiSuggestions) {
                                                                MaterialTheme.colorScheme.onSurfaceVariant
                                                            } else {
                                                                MaterialTheme.colorScheme.onBackground
                                                            },
                                                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                                            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    ) {
                                                        WordWrapText(
                                                            text = suggestion,
                                                            style = LocalTextStyle.current.merge(MaterialTheme.typography.bodyMedium)
                                                                .copy(textAlign = TextAlign.Center),
                                                            maxLines = if (density.largeFontScale > 1f) Int.MAX_VALUE else 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(12.dp))
                                        // pullUp으로 올린 만큼 더해 아래 상자의 위치를 맞춘다.
                                        Spacer(modifier = Modifier.height(with(density) { upwardPx(12.dp).toDp() }))

                                        if (textModeLastMyBubble.isNotBlank() && !isAiCorrectionMode) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 144.9.dp)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(colors.box)
                                                    .border(
                                                        width = 1.dp,
                                                        color = colors.boxBorder,
                                                        shape = RoundedCornerShape(18.dp)
                                                    )
                                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                                verticalArrangement = Arrangement.Top
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_lucide_mic),
                                                        contentDescription = "마이크",
                                                        tint = colors.textGuide,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "지금 이렇게 말하고 있어요",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = colors.textGuide
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(14.dp))
                                                Text(
                                                    text = textModeLastMyBubble,
                                                    style = MaterialTheme.typography.bodyLarge.copy(
                                                        fontSize = MaterialTheme.typography.bodyLarge.fontSize * textScale,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        } else {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 144.9.dp)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(colors.box)
                                                    .border(
                                                        width = 1.dp,
                                                        color = colors.boxBorder,
                                                        shape = RoundedCornerShape(18.dp)
                                                    )
                                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                                verticalArrangement = Arrangement.Top
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.Start
                                                ) {
                                                    Icon(
                                                        painter = painterResource(id = R.drawable.ic_lucide_mic),
                                                        contentDescription = "마이크",
                                                        tint = colors.textGuide,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(10.dp))
                                                    Text(
                                                        text = directSpeakPlaceholderText,
                                                        style = MaterialTheme.typography.bodyLarge.copy(
                                                            fontSize = MaterialTheme.typography.bodyLarge.fontSize * textScale
                                                        ),
                                                        color = colors.textGuide,
                                                        textAlign = TextAlign.Start
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            if (connectionState != WebRtcConnectionState.IN_CALL) {
                                Spacer(modifier = Modifier.weight(1f, fill = false).height(300.dp))
                            }
                            Text(
                                text = "전화 모드를 선택해주세요",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 13.sp
                                ),
                                color = colors.textGuide,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 2.dp),
                                textAlign = TextAlign.Start
                            )
                        }

                        Spacer(
                            modifier = Modifier.height(
                                if (connectionState == WebRtcConnectionState.IN_CALL) 9.32.dp else 10.dp
                            )
                        )

                        if (!isAiCorrectionMode || connectionState != WebRtcConnectionState.IN_CALL) {
                            // 모드 선택 버튼들
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .offset(y = 0.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Button(
                                    onClick = { selectedMode = CallMode.DIRECT },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.3.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selectedMode == CallMode.DIRECT) primaryBlue else colors.box,
                                        contentColor = if (selectedMode == CallMode.DIRECT) Color.White else colors.textStrong
                                    ),
                                    border = if (selectedMode == CallMode.DIRECT) null else BorderStroke(
                                        width = 1.dp,
                                        color = colors.boxBorder
                                    ),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                                ) {
                                    ModeLabel("직접 말하기")
                                }

                                Button(
                                    onClick = {
                                        enterAiCorrectionOverlayFresh()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.3.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selectedMode == CallMode.AI_CORRECTION) primaryBlue else colors.box,
                                        contentColor = if (selectedMode == CallMode.AI_CORRECTION) Color.White else colors.textStrong
                                    ),
                                    border = if (selectedMode == CallMode.AI_CORRECTION) null else BorderStroke(
                                        width = 1.dp,
                                        color = colors.boxBorder
                                    ),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                                ) {
                                    ModeLabel("AI 보정")
                                }

                                Button(
                                    onClick = {
                                        if (isTextModeNavigationInProgress) return@Button
                                        isTextModeNavigationInProgress = true
                                        selectedMode = CallMode.TEXT
                                        val controller = navController
                                        if (controller == null) {
                                            isTextModeNavigationInProgress = false
                                            selectedMode = CallMode.DIRECT
                                            return@Button
                                        }
                                        coroutineScope.launch {
                                            // 상태 변경 리컴포지션 1프레임 이후에 navigate를 호출해
                                            // 실기기에서 간헐적으로 전환이 누락되는 타이밍을 회피한다.
                                            withFrameNanos { }
                                            yield()
                                            runCatching {
                                                controller.navigate("call_typing") {
                                                    launchSingleTop = true
                                                }
                                            }.onFailure {
                                                Log.w("WebRtcInCallScreen", "Failed to navigate to text mode: ${it.message}")
                                            }

                                            // 화면 전환이 실제로 일어나지 않았을 때만 상태 잠금을 복구.
                                            delay(350)
                                            val currentRoute = controller.currentBackStackEntry?.destination?.route
                                            if (currentRoute != "call_typing") {
                                                isTextModeNavigationInProgress = false
                                                selectedMode = CallMode.DIRECT
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.3.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (selectedMode == CallMode.TEXT) primaryBlue else colors.box,
                                        contentColor = if (selectedMode == CallMode.TEXT) Color.White else colors.textStrong
                                    ),
                                    border = if (selectedMode == CallMode.TEXT) null else BorderStroke(
                                        width = 1.dp,
                                        color = colors.boxBorder
                                    ),
                                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                                ) {
                                    ModeLabel("텍스트 통화")
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    } else {
                        BoxWithConstraints(modifier = Modifier.weight(1f, fill = false)) {
                            KeypadScreenContent(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                                fit = keypadFit(maxHeight, density.largeFontScale),
                                onKeyPress = { key ->
                                    playDtmfTone(toneGenerator, key)
                                    webRtcManager.sendDtmf(key)
                                }
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }


                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset(
                            y = if (connectionState == WebRtcConnectionState.IN_CALL) (-14).dp else (-8).dp
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.Transparent)
                                .clickable {
                                    isSpeakerphoneOn = !isSpeakerphoneOn
                                    onSpeakerphoneToggle(isSpeakerphoneOn)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_speaker_fill),
                                contentDescription = "스피커",
                                tint = if (isSpeakerphoneOn) colors.accentCallIcon else controlIconColor,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "스피커",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textControl
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .inCallControlButtonShadow()
                                .clip(CircleShape)
                                .background(Color(0xFFEF3D3D))
                                .clickable(onClick = onEndCall),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_call_end_solar),
                                contentDescription = "통화 종료",
                                tint = Color.White,
                                modifier = Modifier
                                    .fillMaxSize(0.7f)
                                    .offset(x = 1.dp)
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(33.dp)
                                .clip(CircleShape)
                                .background(Color.Transparent)
                                .clickable {
                                    callScreenState = if (callScreenState == CallScreenState.KEYPAD) {
                                        CallScreenState.MODE_SELECT
                                    } else {
                                        CallScreenState.KEYPAD
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_keypad_fill),
                                contentDescription = "숫자 키패드",
                                tint = if (isKeypadActive) colors.accentCallIcon else controlIconColor,
                                modifier = Modifier.size(33.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "숫자 키패드",
                            maxLines = 1,
                            autoSize = largeFontAutoSize(min = 9.sp, max = 12.sp),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textControl
                        )
                    }
                }
            }
            }
        )
    }
}

private enum class CallScreenState {
    MODE_SELECT,
    KEYPAD
}

private enum class CallMode {
    DIRECT,
    AI_CORRECTION,
    TEXT
}

private enum class AiCorrectionOverlayState {
    RECORDING,
    READY_TO_SEND,
    SENT
}

/** 기본 글자 크기에서는 지금 모습 그대로 두고, 글자를 키웠을 때만 칸에 맞춘다. */
@Composable
private fun largeFontAutoSize(min: TextUnit, max: TextUnit): TextAutoSize? =
    if (LocalDensity.current.largeFontScale > 1f) TextAutoSize.StepBased(minFontSize = min, maxFontSize = max) else null

@Composable
private fun ModeLabel(text: String) {
    if (LocalDensity.current.largeFontScale > 1f) {
        Text(
            text = text.replace(' ', '\n'),
            maxLines = 2,
            textAlign = TextAlign.Center,
            autoSize = largeFontAutoSize(min = 8.sp, max = 14.sp),
            overflow = TextOverflow.Ellipsis
        )
    } else {
        Text(text = text, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

/** 말풍선 글. 태블릿에서는 글자를 키우고 한 줄이 길어지지 않게 폭을 제한한다. */
@Composable
private fun BubbleText(text: String, color: Color, textScale: Float, fontWeight: FontWeight) {
    val tablet = LocalTabletLayout.current
    if (tablet == TabletLayout.NONE) {
        Text(
            text = text,
            color = color,
            fontSize = (16 * textScale).sp,
            fontWeight = fontWeight,
            modifier = Modifier.padding(12.dp)
        )
    } else {
        val size = (16 * textScale * LocalDensity.current.tabletBubbleScale(tablet)).sp
        WordWrapText(
            text = text,
            style = LocalTextStyle.current.copy(fontSize = size, lineHeight = size * 1.4f, fontWeight = fontWeight),
            color = color,
            modifier = Modifier.widthIn(max = 440.dp).padding(horizontal = 14.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun captionLineHeight(textScale: Float) =
    MaterialTheme.typography.bodyMedium.lineHeight * textScale.coerceAtLeast(1f)

@Composable
private fun CrisisInterventionPanel(
    remoteText: String,
    interventionText: String,
    textScale: Float
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        WordWrapText(
            text = remoteText.ifBlank { "네, 무엇을 도와드릴까요?" },
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = (MaterialTheme.typography.bodyMedium.fontSize.value * textScale * 1.4f).sp,
                lineHeight = captionLineHeight(textScale) * (if (LocalTabletLayout.current == TabletLayout.NONE) 1f else 1.3f),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            ),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxWidth()
        )

        Surface(
            color = LocalAppColors.current.bubbleMine,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.heightIn(min = 32.dp)
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_shining_ai),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "AI가 \"$interventionText\"를 대신 전달했습니다",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                    color = LocalAppColors.current.textMuted
                )
            }
        }
    }
}

@Composable
private fun KeypadScreenContent(
    modifier: Modifier = Modifier,
    fit: KeypadFit,
    onKeyPress: (Char) -> Unit
) {
    val keypadWidth = 272.dp
    val keypadColumnShift = 13.dp

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        val dialPad = listOf(
            listOf(InCallDialPadKey("1", "ㄱㅋ", ".QZ"), InCallDialPadKey("2", "ㄴ", "ABC"), InCallDialPadKey("3", "ㄷㅌ", "DEF")),
            listOf(InCallDialPadKey("4", "ㄹ", "GHI"), InCallDialPadKey("5", "ㅁ", "JKL"), InCallDialPadKey("6", "ㅂㅍ", "NMO")),
            listOf(InCallDialPadKey("7", "ㅅ", "PRS"), InCallDialPadKey("8", "ㅇ", "TUV"), InCallDialPadKey("9", "ㅈㅊ", "WXY")),
            listOf(InCallDialPadKey("*", ",", ""), InCallDialPadKey("0", "ㅎ", "+"), InCallDialPadKey("#", ";", ""))
        )

        Column(
            modifier = Modifier
                .width(keypadWidth)
                .offset(y = 2.dp)
                .wrapContentHeight(),
            verticalArrangement = Arrangement.spacedBy(fit.gap),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            dialPad.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    row.forEachIndexed { index, key ->
                        val horizontalShift = when (index) {
                            0 -> -keypadColumnShift
                            2 -> keypadColumnShift
                            else -> 0.dp
                        }

                        InCallDialPadButton(
                            key = key,
                            fit = fit,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                key.digit.firstOrNull()?.let { onKeyPress(it) }
                            },
                            horizontalShift = horizontalShift
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InCallDialPadButton(
    key: InCallDialPadKey,
    fit: KeypadFit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    horizontalShift: androidx.compose.ui.unit.Dp = 0.dp
) {
    val pretendard = try {
        FontFamily(Font(R.font.pretendard_medium, FontWeight.Medium))
    } catch (_: Exception) {
        FontFamily.Default
    }
    val digitColor = LocalAppColors.current.textStrong

    Box(
        modifier = Modifier
            .then(modifier)
            .height(66.dp * fit.scale)
            .offset(x = horizontalShift)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            Box(
                modifier = Modifier.height(38.dp * fit.scale),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = key.digit,
                    style = TextStyle(
                        fontSize = fit.keyTextSize(32.sp),
                        fontFamily = pretendard,
                        fontWeight = FontWeight(650),
                        color = digitColor,
                        textAlign = TextAlign.Center
                    ),
                    modifier = when (key.digit) {
                        "*" -> Modifier.offset(y = 7.dp * fit.scale)
                        "0", "#" -> Modifier.offset(x = (-1).dp)
                        else -> Modifier
                    }
                )
            }
            Column(
                modifier = Modifier.height(28.dp * fit.scale),
                verticalArrangement = Arrangement.spacedBy(1.dp * fit.scale, Alignment.Top),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (key.hangul.isNotBlank()) {
                    Text(
                        text = key.hangul,
                        style = TextStyle(
                            fontSize = fit.keyTextSize(12.sp),
                            fontFamily = pretendard,
                            fontWeight = FontWeight(600),
                            color = digitColor,
                            textAlign = TextAlign.Center,
                            letterSpacing = 1.2.sp
                        ),
                        modifier = Modifier
                            .height(14.dp * fit.scale)
                            .offset(y = if (key.hangul == ";") 4.dp * fit.scale else 0.dp)
                    )
                }
                Text(
                    text = key.latin.ifBlank { " " },
                    style = TextStyle(
                        fontSize = fit.keyTextSize(11.sp),
                        fontFamily = pretendard,
                        fontWeight = FontWeight(500),
                        color = if (key.latin.isBlank()) Color.Transparent else digitColor,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.height(13.dp * fit.scale)
                )
            }
        }
    }
}

private data class InCallDialPadKey(val digit: String, val hangul: String, val latin: String)

private fun Modifier.inCallControlButtonShadow() = this.drawBehind {
    val shadowColor = Color(0x4D959DA5).toArgb()
    val transparentColor = Color.Transparent.toArgb()

    drawIntoCanvas { canvas ->
        val paint = Paint()
        val frameworkPaint = paint.nativePaint
        frameworkPaint.color = transparentColor
        frameworkPaint.setShadowLayer(
            24.dp.toPx(),
            0.dp.toPx(),
            8.dp.toPx(),
            shadowColor
        )
        canvas.drawCircle(
            center = center,
            radius = size.minDimension / 2f,
            paint = paint
        )
    }
}

@Composable
private fun KeypadDotsIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        repeat(3) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(tint)
                    )
                }
            }
        }
    }
}

private fun playDtmfTone(toneGenerator: ToneGenerator, key: Char) {
    val tone = when (key) {
        '1' -> ToneGenerator.TONE_DTMF_1
        '2' -> ToneGenerator.TONE_DTMF_2
        '3' -> ToneGenerator.TONE_DTMF_3
        '4' -> ToneGenerator.TONE_DTMF_4
        '5' -> ToneGenerator.TONE_DTMF_5
        '6' -> ToneGenerator.TONE_DTMF_6
        '7' -> ToneGenerator.TONE_DTMF_7
        '8' -> ToneGenerator.TONE_DTMF_8
        '9' -> ToneGenerator.TONE_DTMF_9
        '0' -> ToneGenerator.TONE_DTMF_0
        '*' -> ToneGenerator.TONE_DTMF_S
        '#' -> ToneGenerator.TONE_DTMF_P
        else -> null
    }
    tone?.let { toneGenerator.startTone(it, 140) }
}

private fun formatPhoneNumber(number: String): String {
    return formatPhoneNumberByRule(number)
}

private fun formatDuration(seconds: Long): String {
    val min = seconds / 60
    val sec = seconds % 60
    return "%02d:%02d".format(min, sec)
}

@Preview(showBackground = true)
@Composable
fun WebRtcInCallScreenConnectedPreview() {
    CallaiassistantTheme {
        val context = LocalContext.current
        val webRtcManager = remember { WebRtcManager(context.applicationContext) }
        WebRtcInCallScreen(
            phoneNumber = "01012345678",
            connectionState = WebRtcConnectionState.CONNECTED,
            callDurationSeconds = 0,
            webRtcManager = webRtcManager,
            onEndCall = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
fun WebRtcInCallScreenInCallPreview() {
    CallaiassistantTheme {
        val context = LocalContext.current
        val webRtcManager = remember { WebRtcManager(context.applicationContext) }
        WebRtcInCallScreen(
            phoneNumber = "01012345678",
            connectionState = WebRtcConnectionState.IN_CALL,
            callDurationSeconds = 125,
            webRtcManager = webRtcManager,
            logMessages = listOf(
                "Connecting to WebRTC server...",
                "Offer sent.",
                "ICE candidate received.",
                "Call established."
            ),
            onEndCall = {}
        )
    }
}

private fun AudioManager.isSpeakerActive(): Boolean =
    communicationDevice?.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
