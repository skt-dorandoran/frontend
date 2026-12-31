package org.duckdns.dorandoran.callaiassistant.ui.screens

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.animation.Crossfade
import org.duckdns.dorandoran.callaiassistant.ui.components.foldState
import org.duckdns.dorandoran.callaiassistant.ui.components.FoldableAiNotice
import org.duckdns.dorandoran.callaiassistant.ui.theme.largeFontScale
import org.duckdns.dorandoran.callaiassistant.ui.theme.windowHeight
import org.duckdns.dorandoran.callaiassistant.ui.components.FitHeightText
import org.duckdns.dorandoran.callaiassistant.ui.theme.tabletInputTextStyle
import androidx.compose.material3.LocalTextStyle
import org.duckdns.dorandoran.callaiassistant.ui.components.WordWrapText
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import org.duckdns.dorandoran.callaiassistant.ui.components.atMostRemaining
import org.duckdns.dorandoran.callaiassistant.ui.theme.readableWidth
import org.duckdns.dorandoran.callaiassistant.ui.theme.TabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalTabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.components.SIDE_PANEL_FRACTION
import org.duckdns.dorandoran.callaiassistant.ui.components.TypingPanes
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.text.TextAutoSize
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.imePadding
import androidx.navigation.NavController
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors
import org.duckdns.dorandoran.callaiassistant.auth.AiNotice
import org.duckdns.dorandoran.callaiassistant.ui.components.AiNoticeBanner
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import org.duckdns.dorandoran.callaiassistant.R
import org.duckdns.dorandoran.callaiassistant.SettingsStore
import org.duckdns.dorandoran.callaiassistant.tts.TtsManager
import org.duckdns.dorandoran.callaiassistant.webrtc.CustomAudioDeviceModule
import org.duckdns.dorandoran.callaiassistant.ui.components.RemoteVoiceWaveMini
import org.duckdns.dorandoran.callaiassistant.ui.viewmodel.CallViewModel
import org.duckdns.dorandoran.callaiassistant.ui.viewmodel.MessageOrigin
import org.duckdns.dorandoran.callaiassistant.ui.viewmodel.ChatMessage
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneStore
import org.duckdns.dorandoran.callaiassistant.voiceclone.VoiceCloneTtsApi
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcConnectionState
import org.duckdns.dorandoran.callaiassistant.webrtc.WebRtcManager
import org.duckdns.dorandoran.callaiassistant.util.ContactLookupUtil
import org.duckdns.dorandoran.callaiassistant.util.rememberContactsVersion
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val NOISE_ONLY_REGEX = Regex("^[\\p{Punct}\\s·…]+$")

private fun isMeaningfulConversationText(text: String): Boolean {
    val normalized = text.trim()
    if (normalized.isBlank()) return false
    if (normalized.length == 1 && !normalized[0].isLetterOrDigit()) return false
    if (NOISE_ONLY_REGEX.matches(normalized)) return false
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallTypingScreen(
    navController: NavController,
    viewModel: CallViewModel,
    webRtcManager: WebRtcManager,
    onEndCall: () -> Unit,
    isReconnecting: Boolean = webRtcManager.isReconnecting.collectAsState().value
) {
    val callInfo by viewModel.callInfo.collectAsState()
    val messages by viewModel.messages.collectAsState()
    var inputText by remember { mutableStateOf(TextFieldValue()) }
    val colors = LocalAppColors.current
    val tablet = LocalTabletLayout.current
    val isSideBySide = tablet == TabletLayout.SIDE_BY_SIDE
    val typingBodyBackground = colors.typingBackground
    // 태블릿에서는 추천 답변, 빠른 문구, 입력칸을 같은 크기로 키운다.
    val inputTextStyle = MaterialTheme.typography.bodyMedium.let {
        if (tablet == TabletLayout.NONE) it else LocalDensity.current.tabletInputTextStyle(it)
    }
    val smallTextStyle = if (tablet == TabletLayout.NONE) MaterialTheme.typography.bodySmall else inputTextStyle
    val context = LocalContext.current
    val contactsVersion = rememberContactsVersion(context)
    val textScale = SettingsStore.getCallTextScale(context)
    val audioManager = remember {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
    }
    var messageTts by remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    var isTtsReady by remember { mutableStateOf(false) }
    var isSendingMessage by remember { mutableStateOf(false) }
    var isSendingAiSuggestion by remember { mutableStateOf(false) }
    var isInlineKeypadVisible by remember { mutableStateOf(false) }
    var isBackNavigationInProgress by remember { mutableStateOf(false) }
    val authNotice by ApiClient.auth.notice.collectAsState()
    val aiNotice = if (isReconnecting) AiNotice.RECONNECTING else authNotice
    val voiceId = remember { VoiceCloneStore.getVoiceId(context) }
    val isVoiceCloneEnabled = remember { SettingsStore.isVoiceCloneEnabled(context) }
    val toneGenerator = remember { ToneGenerator(AudioManager.STREAM_DTMF, 80) }
    val coroutineScope = rememberCoroutineScope()
    val oneClickReplies = remember { SettingsStore.getOneClickReplies(context) }
    val oneClickScrollState = rememberScrollState()
    val visibleOneClickReplies = remember(oneClickReplies) { oneClickReplies.filter { it.isNotBlank() } }
    val displayMessages = remember(messages) {
        messages.filter { isMeaningfulConversationText(it.text) }
    }
    val aiSuggestionTop1 by viewModel.aiSuggestionTop1.collectAsState()
    val aiSuggestionTop2 by viewModel.aiSuggestionTop2.collectAsState()
    val isRefreshingAiSuggestions by viewModel.isRefreshingAiSuggestions.collectAsState()
    val remoteAudioLevel by webRtcManager.remoteAudioLevel.collectAsState()
    val isRemoteSpeaking by webRtcManager.isRemoteSpeaking.collectAsState()
    val connectionState by webRtcManager.connectionState.collectAsState()
    val silenceIntervention by viewModel.silenceIntervention.collectAsState()
    val sharedSuggestions = listOf(aiSuggestionTop1, aiSuggestionTop2)
    val typingHeaderDisplayInfo by produceState(
        initialValue = ContactLookupUtil.DisplayInfo(primary = callInfo.phoneNumber.ifBlank { "상대방" }, secondary = ""),
        key1 = callInfo.phoneNumber,
        key2 = contactsVersion
    ) {
        value = ContactLookupUtil.resolveDisplayInfo(context, callInfo.phoneNumber)
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    // 큰 글자에서는 입력줄이 76dp보다 높아진다.
    var bottomBarHeight by remember { mutableStateOf(76.dp) }
    val space = typingSpace(isSideBySide)
    val quickReplyCount = visibleOneClickReplies.size
    // 빠른 문구를 펼쳐 추천 답변이 가려진 동안 새 추천이 왔는지 알린다.
    var seenSuggestions by remember { mutableStateOf(sharedSuggestions) }
    val hidesSuggestions = space == TypingSpace.TINY && viewModel.isQuickRepliesOpened && quickReplyCount > 0
    if (!hidesSuggestions) SideEffect { seenSuggestions = sharedSuggestions }
    val hasNewSuggestions = hidesSuggestions && seenSuggestions != sharedSuggestions
    val quickReplyToggle: @Composable (Modifier) -> Unit = { modifier ->
        FoldToggle(
            text = when {
                hasNewSuggestions -> "새 추천 답변 ${sharedSuggestions.count { it.isNotBlank() }}개"
                hidesSuggestions -> "추천 답변 ${sharedSuggestions.count { it.isNotBlank() }}개"
                else -> "빠른 문구 ${quickReplyCount}개"
            },
            // 한 줄에서 번갈아 보일 때는 늘 가려진 쪽의 이름을 보이므로 접힌 상태다.
            isOpened = viewModel.isQuickRepliesOpened && space != TypingSpace.TINY,
            onOpenedChange = { viewModel.isQuickRepliesOpened = !viewModel.isQuickRepliesOpened },
            isHighlighted = hasNewSuggestions,
            enabled = !isInlineKeypadVisible,
            textStyle = smallTextStyle,
            modifier = modifier
        )
    }

    DisposableEffect(webRtcManager) {
        webRtcManager.setTextCallModeActive(true)
        onDispose {
            webRtcManager.setTextCallModeActive(false)
        }
    }

    fun sendMessageNow(rawText: String) {
        val textToSend = rawText.trim()
        if (textToSend.isEmpty() || isSendingMessage || isInlineKeypadVisible) return
        val isAiSuggestionText = sharedSuggestions.contains(textToSend)
        isSendingMessage = true
        isSendingAiSuggestion = isAiSuggestionText
        viewModel.sendMessage(
            textToSend,
            origin = if (isAiSuggestionText) MessageOrigin.AI_SUGGESTION else MessageOrigin.TEXT_MODE
        )
        val markSendDone = {
            isSendingMessage = false
            isSendingAiSuggestion = false
        }
        if (isTtsReady) {
            if (isVoiceCloneEnabled && !voiceId.isNullOrBlank()) {
                val callIdStr = "call_typing_${System.currentTimeMillis()}"
                val contextSafe = context.applicationContext
                coroutineScope.launch {
                    val wavFile = VoiceCloneTtsApi.synthesizeVoiceClone(
                        callId = callIdStr,
                        text = textToSend,
                        voiceId = voiceId,
                        sourceType = "ai_response",
                        context = contextSafe
                    )
                    if (wavFile != null && wavFile.exists()) {
                        withContext(Dispatchers.IO) {
                            org.duckdns.dorandoran.callaiassistant.tts.SherpaOnnxTtsManager.playWavFile(
                                wavFile = wavFile,
                                audioManager = audioManager,
                                onDone = {
                                    Log.d("CallTypingScreen", "VoiceClone TTS playback completed")
                                    markSendDone()
                                }
                            )
                        }
                    } else {
                        TtsManager.speak(
                            tts = messageTts,
                            text = textToSend,
                            audioManager = audioManager,
                            onDone = {
                                Log.d("CallTypingScreen", "Fallback TTS playback completed")
                                markSendDone()
                            }
                        )
                    }
                }
            } else {
                TtsManager.speak(
                    tts = messageTts,
                    text = textToSend,
                    audioManager = audioManager,
                    onDone = {
                        Log.d("CallTypingScreen", "TTS playback completed")
                        markSendDone()
                    }
                )
            }
        } else {
            markSendDone()
        }
    }

    // 침묵 안내. 조건과 간격은 음성 통화 화면과 같고, 내 글을 읽어 주는 중에는 재생하지 않는다.
    LaunchedEffect(silenceIntervention.eventId, connectionState, isRemoteSpeaking) {
        if (!silenceIntervention.visible || silenceIntervention.eventId <= 0L) return@LaunchedEffect
        if (!SettingsStore.isSilenceInterventionTtsEnabled(context) ||
            connectionState != WebRtcConnectionState.IN_CALL ||
            isRemoteSpeaking || isSendingMessage || !isTtsReady
        ) {
            viewModel.dismissSilenceIntervention()
            return@LaunchedEffect
        }
        val text = silenceIntervention.interventionText.ifBlank { "잠시만요" }
        try {
            webRtcManager.markInterventionPlaybackStarted()
            val wavFile = if (isVoiceCloneEnabled && !voiceId.isNullOrBlank()) {
                VoiceCloneTtsApi.synthesizeVoiceClone(
                    callId = "call_typing_${System.currentTimeMillis()}",
                    text = text,
                    voiceId = voiceId,
                    sourceType = "crisis_intervention",
                    context = context.applicationContext
                )
            } else {
                null
            }
            // 음성을 만드는 사이에 보낸 글이 있으면 그 글을 끊지 않는다.
            if (isSendingMessage) {
                wavFile?.delete()
                return@LaunchedEffect
            }
            viewModel.sendMessage(text, origin = MessageOrigin.SILENCE_INTERVENTION)
            val onDone = { webRtcManager.markInterventionPlaybackFinished() }
            if (wavFile != null && wavFile.exists()) {
                withContext(Dispatchers.IO) {
                    org.duckdns.dorandoran.callaiassistant.tts.SherpaOnnxTtsManager.playWavFile(
                        wavFile = wavFile,
                        audioManager = audioManager,
                        onDone = onDone
                    )
                }
            } else {
                TtsManager.speak(tts = messageTts, text = text, audioManager = audioManager, onDone = onDone)
            }
            delay(8000)
        } finally {
            webRtcManager.markInterventionPlaybackFinished()
            viewModel.dismissSilenceIntervention()
        }
    }

    // TTS 초기화 - 통화 시작 시 1회만
    LaunchedEffect(Unit) {
        TtsManager.initializeForCall(
            context = context,
            onReady = { tts ->
                messageTts = tts
                isTtsReady = true
                Log.d("CallTypingScreen", "TTS ready for CallTypingScreen")
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            // TTS 종료하지 말고 (다른 화면에서 사용할 수 있음) 큐만 정리
            CustomAudioDeviceModule.clearTtsQueue()
            messageTts = null
            isTtsReady = false
            toneGenerator.release()
        }
    }

    // 메시지가 추가되면 스크롤을 가장 아래로 즉시 이동
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(index = 0)
        }
    }
    
    // 입력 필드 포커스 시에도 스크롤 유지
    LaunchedEffect(inputText.text) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(index = 0)
        }
    }
    
    val refreshButton: @Composable () -> Unit = {
        val refreshInfiniteTransition = rememberInfiniteTransition(label = "typing_refresh_rotation")
        val refreshRotationAngle by refreshInfiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = -360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "typing_refresh_angle"
        )
        IconButton(
            enabled = !isRefreshingAiSuggestions && !isInlineKeypadVisible,
            onClick = { viewModel.refreshAiSuggestions() },
            modifier = Modifier.size(22.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_redirect_refresh),
                contentDescription = "추천 새로고침",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(12.6.dp)
                    .rotate(if (isRefreshingAiSuggestions) refreshRotationAngle else 0f)
            )
        }
    }
    val suggestionHeader: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Lightbulb,
                contentDescription = "AI 추천",
                tint = Color(0xFFFFC107),
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isSendingAiSuggestion) "AI 추천 답변 전송 중.." else "AI 추천 답변",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.width(6.dp))
            refreshButton()
        }
    }
    val quickReplies: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            modifier = modifier.fadeEnd(space != TypingSpace.NORMAL && oneClickScrollState.canScrollForward).horizontalScroll(oneClickScrollState),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            visibleOneClickReplies.forEach { reply ->
                OutlinedButton(
                    enabled = !isInlineKeypadVisible,
                    onClick = {
                        inputText = TextFieldValue(
                            text = reply,
                            selection = TextRange(reply.length)
                        )
                    },
                    border = BorderStroke(1.dp, colors.inputBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = reply,
                        style = smallTextStyle,
                        color = colors.textReply,
                        maxLines = 1
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(typingBodyBackground)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(typingBodyBackground)
        ) {
        // TopBar (고정)
        TopAppBar(
            title = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start
                ) {
                    RemoteVoiceWaveMini(
                        level = remoteAudioLevel,
                        modifier = Modifier.size(width = 20.dp, height = 18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = typingHeaderDisplayInfo.primary,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 16.sp),
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = callInfo.callTime,
                        softWrap = false,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            navigationIcon = {
                IconButton(
                    enabled = !isBackNavigationInProgress,
                    onClick = {
                        if (isBackNavigationInProgress) return@IconButton
                        isBackNavigationInProgress = true
                        val popped = navController.popBackStack()
                        if (!popped) {
                            isBackNavigationInProgress = false
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "뒤로가기"
                    )
                }
            },
            actions = {
                if (space == TypingSpace.TINY && quickReplyCount > 0) quickReplyToggle(Modifier.padding(end = 12.dp))
                IconButton(
                    onClick = onEndCall,
                    modifier = Modifier
                        .padding(end = 20.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFEF3D3D))
                        .padding(4.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_solar_phone_bold),
                        contentDescription = "통화 종료",
                        tint = Color.Unspecified,
                        modifier = Modifier
                            .size(25.3.dp)
                            .offset(x = 2.dp)
                    )
                }
            },
            expandedHeight = if (space == TypingSpace.TINY) 48.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = colors.panel
            )
        )

        // 입력줄 높이를 먼저 정하고 남은 자리를 안내, 대화, 추천 답변이 나눠 쓴다.
        TypingPanes(
            sideBySide = isSideBySide,
            modifier = Modifier
                .weight(1f)
                .then(
                    if (isSideBySide) {
                        Modifier
                            .drawBehind {
                                val left = size.width * (1f - SIDE_PANEL_FRACTION)
                                drawRect(colors.panel, topLeft = Offset(left, 0f), size = Size(size.width - left, size.height))
                            }
                            .imePadding()
                    } else {
                        Modifier
                    }
                ),
            notice = {
            aiNotice?.let {
                when {
                    space == TypingSpace.TINY -> Unit
                    space == TypingSpace.SHORT -> FoldableAiNotice(
                        notice = it,
                        textScale = textScale,
                        isOpened = viewModel.isNoticeOpened,
                        onOpenedChange = { opened -> viewModel.isNoticeOpened = opened },
                        modifier = Modifier
                            .then(
                                if (viewModel.isNoticeOpened) {
                                    Modifier.atMostRemaining { height -> height * 6 / 10 }.verticalScroll(rememberScrollState())
                                } else {
                                    Modifier
                                }
                            )
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                    )
                    else -> AiNoticeBanner(
                        notice = it,
                        textScale = textScale,
                        modifier = Modifier
                            .atMostRemaining { height -> height * 6 / 10 }
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                    )
                }
            }

            },
            messages = {
            // 메시지 영역 (스크롤 가능)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(typingBodyBackground)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    reverseLayout = true
                ) {
                    // 메시지를 역순으로 표시 (최신 메시지가 맨 아래)
                    items(displayMessages.size) { index ->
                        val message = displayMessages[displayMessages.size - 1 - index]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (message.isFromMe) Arrangement.End else Arrangement.Start
                        ) {
                            if (!message.isFromMe) {
                                RemoteMessageBubble(
                                    message = message,
                                    textScale = textScale,
                                    textFontWeight = FontWeight.SemiBold
                                )
                            } else {
                                MyMessageBubble(
                                    message = message,
                                    textScale = textScale,
                                    textFontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            },
            suggestions = {
            if (space != TypingSpace.NORMAL) {
                CompactSuggestions(
                    suggestions = sharedSuggestions,
                    space = space,
                    isLoading = isRefreshingAiSuggestions,
                    controlsEnabled = !isInlineKeypadVisible,
                    textStyle = inputTextStyle,
                    quickReplies = quickReplies.takeIf { quickReplyCount > 0 },
                    // 큰 글자에서는 제목 옆에 문구 하나도 다 보이지 않아 접는다.
                    quickReplyToggle = quickReplyToggle.takeIf { space == TypingSpace.SHORT && density.largeFontScale > 1f },
                    isQuickRepliesOpened = viewModel.isQuickRepliesOpened,
                    header = suggestionHeader,
                    refreshButton = refreshButton,
                    onClick = { if (!isRefreshingAiSuggestions && it.isNotBlank()) sendMessageNow(it) },
                    modifier = Modifier
                        .background(if (isSideBySide) colors.panel else typingBodyBackground)
                        .alpha(if (isSideBySide && isInlineKeypadVisible) 0f else 1f)
                )
            } else {
            // 입력 블럭 바로 위 고정 AI 추천 답변
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (isSideBySide) colors.panel else typingBodyBackground)
                    // 추천 답변이 길어도 대화가 보일 자리를 남긴다.
                    .atMostRemaining { height -> if (isSideBySide) height else height - with(density) { 40.dp.roundToPx() } }
                    .verticalScroll(rememberScrollState())
                    // 가로에서는 숫자 키패드가 추천 답변 자리까지 올라오므로 그동안 가린다.
                    .alpha(if (isSideBySide && isInlineKeypadVisible) 0f else 1f)
                    .padding(start = 16.dp, end = 16.dp, top = if (isSideBySide) 4.dp else 0.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                suggestionHeader()

                sharedSuggestions.forEach { suggestion ->
                    SuggestionButton(
                        text = suggestion,
                        isLoading = isRefreshingAiSuggestions,
                        controlsEnabled = !isInlineKeypadVisible,
                        useGradientBorder = true,
                        textStyle = inputTextStyle,
                        modifier = when (tablet) {
                            TabletLayout.NONE -> Modifier.fillMaxWidth(0.62f)
                            TabletLayout.STACKED -> Modifier.width(400.dp)
                            TabletLayout.SIDE_BY_SIDE -> Modifier.fillMaxWidth()
                        },
                        onClick = {
                            if (isRefreshingAiSuggestions || suggestion.isBlank()) return@SuggestionButton
                            sendMessageNow(suggestion)
                        }
                    )
                }
            }
            }
            },
            input = {
        // BottomBar (고정)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .onSizeChanged { bottomBarHeight = with(density) { it.height.toDp() } },
            color = colors.panel,
            shadowElevation = 0.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = if (space == TypingSpace.NORMAL) 12.dp else 4.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val inputFieldBorderColor = colors.inputBorder
                    if (space == TypingSpace.NORMAL && visibleOneClickReplies.isNotEmpty() && !isInlineKeypadVisible) {
                        quickReplies(Modifier.fillMaxWidth().padding(bottom = 12.dp))
                    }

                    // 입력창 (항상 보이도록 오버레이 밖으로 분리)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { isInlineKeypadVisible = !isInlineKeypadVisible },
                            modifier = Modifier
                                .height(52.dp)
                                .width(36.dp)
                                .align(Alignment.CenterVertically)
                                .offset(y = 1.dp)
                        ) {
                            TypingKeypadDotsIcon(
                                tint = if (isInlineKeypadVisible) colors.accentTyping else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            val fieldShape = RoundedCornerShape(24.dp)
                            val inputEnabled = inputText.text.isNotBlank() && !isSendingMessage && !isInlineKeypadVisible

                            BasicTextField(
                                value = inputText,
                                onValueChange = { inputText = it },
                                maxLines = when {
                                    space == TypingSpace.NORMAL -> 3
                                    density.largeFontScale > 1f -> 1
                                    else -> 2
                                },
                                textStyle = inputTextStyle.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .clip(fieldShape)
                                    .border(1.dp, inputFieldBorderColor, fieldShape)
                                    .background(colors.panel)
                                    .padding(start = 16.dp, end = 58.dp)
                            ) { innerTextField ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                if (inputText.text.isEmpty()) {
                                    Text(
                                        text = "AI가 대신 말할 내용을 입력해주세요",
                                        style = smallTextStyle,
                                        maxLines = if (space == TypingSpace.NORMAL) Int.MAX_VALUE else 1,
                                        autoSize = if (space == TypingSpace.NORMAL) {
                                            null
                                        } else {
                                            TextAutoSize.StepBased(minFontSize = (10f / density.fontScale).sp, maxFontSize = smallTextStyle.fontSize)
                                        },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                innerTextField()
                                }
                            }

                            IconButton(
                                onClick = {
                                    val textToSend = inputText.text.trim()
                                    if (textToSend.isEmpty()) return@IconButton
                                    inputText = TextFieldValue()
                                    sendMessageNow(textToSend)
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .size(43.2.dp),
                                enabled = inputEnabled
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_send_blue),
                                    contentDescription = "전송",
                                    tint = Color.Unspecified,
                                    modifier = Modifier
                                        .size(32.4.dp)
                                        .alpha(if (inputEnabled) 1f else 0.4f)
                                )
                            }
                        }
                    }
                }
            }
        }
            }
        )
        }

        AnimatedVisibility(
            visible = isInlineKeypadVisible,
            modifier = Modifier
                .align(if (isSideBySide) Alignment.BottomEnd else Alignment.BottomCenter)
                .fillMaxWidth(if (isSideBySide) SIDE_PANEL_FRACTION else 1f)
                .padding(start = 0.dp, end = 0.dp, bottom = if (bottomBarHeight > 77.dp) bottomBarHeight else 76.dp)
                .zIndex(3f),
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
        ) {
            val keypadShape = RoundedCornerShape(
                topStart = 40.dp,
                topEnd = 40.dp,
                bottomStart = 0.dp,
                bottomEnd = 0.dp
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(keypadShape)
                    .drawWithContent {
                        drawContent()
                        val shadowHeight = 18.dp.toPx()
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.03f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = shadowHeight
                            )
                        )
                    },
                shape = keypadShape,
                color = colors.panel.copy(alpha = 0.88f),
                tonalElevation = 0.dp,
                shadowElevation = 0.dp
            ) {
                BoxWithConstraints {
                    TypingModeKeypadContent(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .readableWidth(480.dp)
                            .padding(start = 10.dp, end = 10.dp, top = 40.dp, bottom = 14.dp),
                        // 위아래 여백 54dp와 간격 30dp를 뺀 높이를 네 줄이 나눠 쓴다.
                        keySize = ((maxHeight - 84.dp) / 4).coerceIn(48.dp, 72.dp),
                        onKeyPress = { key ->
                            playTypingModeDtmfTone(toneGenerator, key)
                            webRtcManager.sendDtmf(key)
                        }
                    )
                }
            }
        }
    }
}


/** 머리말 아래에서 대화, 추천 답변, 입력줄이 쓸 수 있는 자리. 키보드가 열리거나 분할 화면이면 줄어든다. */
private enum class TypingSpace {
    NORMAL,

    /** 빠른 문구와 추천 답변 제목을 한 줄로 합치고 여백을 줄인다. */
    SHORT,

    /** 추천 답변을 가로로 나란히 두고, 안내와 빠른 문구는 키보드를 닫을 때까지 숨긴다. */
    TINY
}

@Composable
private fun typingSpace(sideBySide: Boolean): TypingSpace {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val height = windowHeight()
    val space by remember(density, ime, height, sideBySide) {
        derivedStateOf {
            val visible = height - with(density) { ime.getBottom(density).toDp() }
            when {
                visible < (if (sideBySide) 300.dp else 360.dp) -> TypingSpace.TINY
                // 세로에서는 안내, 대화 두 줄, 추천 답변, 입력줄이 위아래로 쌓여 자리가 더 필요하다.
                visible < (if (sideBySide) 400.dp else 590.dp) * (1f + 0.35f * (density.largeFontScale - 1f).coerceAtMost(1f)) -> TypingSpace.SHORT
                else -> TypingSpace.NORMAL
            }
        }
    }
    return space
}

/** 접은 항목의 이름과 개수를 보이고, 누르면 펴거나 접는다. 빠른 문구 버튼과 같은 모양이다. */
@Composable
private fun FoldToggle(
    text: String,
    isOpened: Boolean,
    onOpenedChange: (Boolean) -> Unit,
    isHighlighted: Boolean,
    enabled: Boolean,
    textStyle: TextStyle,
    modifier: Modifier = Modifier
) {
    val color = if (isHighlighted) MaterialTheme.colorScheme.primary else LocalAppColors.current.textReply
    OutlinedButton(
        enabled = enabled,
        onClick = { onOpenedChange(!isOpened) },
        border = BorderStroke(1.dp, if (isHighlighted) color else LocalAppColors.current.inputBorder),
        contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        modifier = modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            foldState(isOpened, onOpenedChange)
        }
    ) {
        Text(
            text = text,
            color = color,
            fontWeight = if (isHighlighted) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(
                minFontSize = (10f / LocalDensity.current.fontScale).sp,
                maxFontSize = textStyle.fontSize,
                stepSize = 0.5.sp
            ),
            style = textStyle,
            modifier = Modifier.weight(1f, fill = false)
        )
        Icon(
            imageVector = if (isOpened) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = color,
            modifier = Modifier.padding(start = 2.dp).size(16.dp)
        )
    }
}

/** 옆으로 더 있을 때 오른쪽 끝을 흐리게 해 잘린 것처럼 보이지 않게 한다. */
private fun Modifier.fadeEnd(isFaded: Boolean): Modifier = if (!isFaded) this else this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val fade = 24.dp.toPx()
        drawRect(
            brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fade, endX = size.width),
            topLeft = Offset(size.width - fade, 0f),
            size = Size(fade, size.height),
            blendMode = BlendMode.DstIn
        )
    }

/** 높이가 모자랄 때의 추천 답변. 두 개가 남은 높이를 나눠 쓰고, 글은 칸에 맞춰 줄인다. */
@Composable
private fun CompactSuggestions(
    suggestions: List<String>,
    space: TypingSpace,
    isLoading: Boolean,
    controlsEnabled: Boolean,
    textStyle: TextStyle,
    quickReplies: (@Composable (Modifier) -> Unit)?,
    quickReplyToggle: (@Composable (Modifier) -> Unit)?,
    isQuickRepliesOpened: Boolean,
    header: @Composable () -> Unit,
    refreshButton: @Composable () -> Unit,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val button: @Composable (String, Modifier) -> Unit = { text, buttonModifier ->
        SuggestionButton(
            text = text,
            isLoading = isLoading,
            controlsEnabled = controlsEnabled,
            useGradientBorder = true,
            textStyle = textStyle,
            fitsHeight = true,
            modifier = buttonModifier,
            onClick = { onClick(text) }
        )
    }
    if (space == TypingSpace.TINY) {
        // 자리가 한 줄뿐이라 추천 답변과 빠른 문구를 번갈아 보인다. 바꾸는 버튼은 머리말에 있다.
        Crossfade(
            targetState = isQuickRepliesOpened && quickReplies != null,
            label = "typing_replies",
            modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
        ) { showsQuickReplies ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showsQuickReplies) {
                    quickReplies?.invoke(Modifier.weight(1f))
                } else {
                    suggestions.forEach { button(it, Modifier.weight(1f)) }
                    refreshButton()
                }
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    quickReplies == null -> Spacer(modifier = Modifier.weight(1f))
                    quickReplyToggle == null -> quickReplies(Modifier.weight(1f))
                    isQuickRepliesOpened -> {
                        quickReplyToggle(Modifier)
                        quickReplies(Modifier.weight(1f))
                    }
                    else -> Box(modifier = Modifier.weight(1f)) { quickReplyToggle(Modifier) }
                }
                if (quickReplyToggle == null || !isQuickRepliesOpened) header()
            }
            suggestions.forEach { button(it, Modifier.fillMaxWidth().weight(1f, fill = false)) }
        }
    }
}

@Composable
private fun SuggestionButton(
    text: String,
    isLoading: Boolean,
    controlsEnabled: Boolean = true,
    useGradientBorder: Boolean = false,
    textStyle: TextStyle,
    fitsHeight: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    // 태블릿에서 큰 글자로 세 줄이 되면 둥근 모서리에 글이 닿지 않게 한다. 두 줄까지는 모양이 같다.
    val shape = RoundedCornerShape(if (LocalTabletLayout.current == TabletLayout.NONE && !fitsHeight) 999.dp else 32.dp)
    val gradientBrush = Brush.horizontalGradient(
        colors = listOf(
            Color(0xFF8B79F6),
            Color(0xFF7B8CF8),
            Color(0xFF6BA3F8),
            Color(0xFF67BCCF),
            Color(0xFF7ADFD0)
        )
    )
    OutlinedButton(
        onClick = onClick,
        enabled = controlsEnabled && !isLoading && text.isNotBlank(),
        modifier = if (!isLoading && useGradientBorder) {
            modifier.border(width = 1.5.dp, brush = gradientBrush, shape = shape)
        } else {
            modifier
        },
        shape = shape,
        contentPadding = if (fitsHeight) PaddingValues(horizontal = 16.dp, vertical = 4.dp) else ButtonDefaults.ContentPadding,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (isLoading) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
            } else {
                LocalAppColors.current.box
            },
            contentColor = if (isLoading) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        border = BorderStroke(
            if (!isLoading && useGradientBorder) 0.dp else 1.dp,
            if (isLoading) {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            } else if (useGradientBorder) {
                Color.Transparent
            } else {
                LocalAppColors.current.buttonBorder
            }
        )
    ) {
        if (fitsHeight) {
            FitHeightText(
                text = text,
                style = LocalTextStyle.current.merge(textStyle).copy(fontWeight = FontWeight.Normal, textAlign = TextAlign.End)
            )
            return@OutlinedButton
        }
        WordWrapText(
            text = text,
            style = LocalTextStyle.current.merge(textStyle)
                .copy(fontWeight = FontWeight.Normal, textAlign = TextAlign.End),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.5.dp)
        )
    }
}

@Composable
private fun TypingModeKeypadContent(
    modifier: Modifier = Modifier,
    keySize: Dp,
    onKeyPress: (Char) -> Unit
) {
    val dialPad = listOf(
        listOf(TypingModeDialPadKey("1", "ㄱㅋ", ".QZ"), TypingModeDialPadKey("2", "ㄴ", "ABC"), TypingModeDialPadKey("3", "ㄷㅌ", "DEF")),
        listOf(TypingModeDialPadKey("4", "ㄹ", "GHI"), TypingModeDialPadKey("5", "ㅁ", "JKL"), TypingModeDialPadKey("6", "ㅂㅍ", "NMO")),
        listOf(TypingModeDialPadKey("7", "ㅅ", "PRS"), TypingModeDialPadKey("8", "ㅇ", "TUV"), TypingModeDialPadKey("9", "ㅈㅊ", "WXY")),
        listOf(TypingModeDialPadKey("*", ",", ""), TypingModeDialPadKey("0", "ㅎ", "+"), TypingModeDialPadKey("#", ";", ""))
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        dialPad.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                row.forEach { key ->
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        TypingModeDialPadButton(
                            key = key,
                            size = keySize,
                            onClick = {
                                key.digit.firstOrNull()?.let { onKeyPress(it) }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TypingModeDialPadButton(
    key: TypingModeDialPadKey,
    size: Dp,
    onClick: () -> Unit
) {
    // 숫자(28sp)와 두 줄 글자(16sp씩)의 줄 높이를 합한 것이 키보다 커지면 키에 맞는 크기로 줄인다.
    val density = LocalDensity.current
    val isTooTall = with(density) { 28.sp.toDp() + 16.sp.toDp() * 2 > size }
    fun TextStyle.fit() = if (!isTooTall) this else with(density) {
        val ratio = size / 62.dp
        copy(fontSize = (fontSize.value * ratio).dp.toSp(), lineHeight = (lineHeight.value / fontSize.value).em)
    }
    Box(
        modifier = Modifier
            .size(size)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = key.digit,
                style = MaterialTheme.typography.titleLarge.fit(),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (key.hangul.isNotBlank() || key.latin.isNotBlank()) {
                Text(
                    text = key.hangul,
                    style = MaterialTheme.typography.labelSmall.fit(),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = key.latin.ifBlank { " " },
                    style = MaterialTheme.typography.labelSmall.fit(),
                    color = if (key.latin.isBlank()) Color.Transparent else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

private data class TypingModeDialPadKey(val digit: String, val hangul: String, val latin: String)

@Composable
private fun TypingKeypadDotsIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            repeat(3) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .size(3.dp)
                                .clip(CircleShape)
                                .background(tint)
                        )
                    }
                }
            }
        }
    }
}

private fun playTypingModeDtmfTone(toneGenerator: ToneGenerator, key: Char) {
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
