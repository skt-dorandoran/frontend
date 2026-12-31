package org.duckdns.dorandoran.callaiassistant

import org.duckdns.dorandoran.callaiassistant.ui.components.WordWrapText
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalInDetailPane
import org.duckdns.dorandoran.callaiassistant.ui.theme.TabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalTabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.screens.AccessCodeScreen
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import org.duckdns.dorandoran.callaiassistant.ui.theme.readableWidth
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors
import org.duckdns.dorandoran.callaiassistant.auth.AuthState
import org.duckdns.dorandoran.callaiassistant.ui.theme.CallaiassistantTheme
import org.duckdns.dorandoran.callaiassistant.util.ApiClient
import kotlin.math.roundToInt
import org.duckdns.dorandoran.callaiassistant.ui.components.FilledSwitch

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CallaiassistantTheme {
                SettingsScreen(
                    onOpen = { startActivity(Intent(this, it.activity)) },
                    onBack = { finish() }
                )
            }
        }
    }
}

internal enum class SettingsDetail(val activity: Class<out ComponentActivity>) {
    ACCESS_CODE(AccessCodeActivity::class.java),
    VOICE_CLONE(VoiceCloneSettingsActivity::class.java),
    MY_PHONE_NUMBER(MyPhoneNumberActivity::class.java),
    ONE_CLICK_REPLY(OneClickReplyActivity::class.java),
    PERMISSIONS(CallPermissionsActivity::class.java),
    CALL_INTRO(CallIntroPromptActivity::class.java)
}

/** 휴대폰에서는 목록만 보이고 항목을 새 화면으로 연다. 태블릿에서는 왼쪽 목록에서 고른 항목을 오른쪽에 보인다. */
@Composable
private fun SettingsScreen(onOpen: (SettingsDetail) -> Unit, onBack: () -> Unit) {
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val isTablet = LocalTabletLayout.current != TabletLayout.NONE
    // 글자를 크게 키워 목록이 좁아지면 한 화면씩 보인다.
    val twoPane = isTablet && width / LocalDensity.current.fontScale.coerceAtLeast(1f) >= 400.dp
    var opened by rememberSaveable { mutableStateOf<SettingsDetail?>(null) }
    val shown = opened ?: SettingsDetail.ACCESS_CODE

    BackHandler(enabled = opened != null && !twoPane) { opened = null }
    Row(modifier = Modifier.fillMaxSize()) {
        if (twoPane || opened == null) {
            Box(modifier = Modifier.weight(0.42f)) {
                SettingsContent(
                    selected = if (twoPane) shown else null,
                    onOpen = { if (isTablet) opened = it else onOpen(it) },
                    onBack = onBack
                )
            }
        }
        if (twoPane) VerticalDivider(color = LocalAppColors.current.divider)
        if (twoPane || opened != null) {
            CompositionLocalProvider(LocalInDetailPane provides twoPane) {
                Box(
                    modifier = Modifier
                        .weight(0.58f)
                        // 입력을 시작한 항목은 폴드를 접어도 그대로 보인다.
                        .onFocusChanged { if (it.hasFocus && opened == null) opened = shown }
                ) {
                    key(shown) { SettingsDetailContent(shown, onClose = { opened = null }) }
                }
            }
        }
    }
}

@Composable
private fun SettingsDetailContent(detail: SettingsDetail, onClose: () -> Unit) {
    val context = LocalContext.current
    val inPane = LocalInDetailPane.current
    when (detail) {
        SettingsDetail.ACCESS_CODE -> AccessCodeScreen(
            skipLabel = if (inPane) null else "닫기",
            onSkip = onClose,
            onRegistered = {
                Toast.makeText(context, "접속 코드를 등록했어요.", Toast.LENGTH_SHORT).show()
                if (!inPane) onClose()
            }
        )
        SettingsDetail.VOICE_CLONE -> VoiceCloneSettingsContent(onBack = onClose)
        // 옆 칸에서는 저장해도 화면이 닫히지 않으므로 저장됐다고 알린다.
        SettingsDetail.MY_PHONE_NUMBER -> MyPhoneNumberContent(
            onBack = {
                if (inPane) Toast.makeText(context, "저장되었어요", Toast.LENGTH_SHORT).show() else onClose()
            }
        )
        SettingsDetail.ONE_CLICK_REPLY -> OneClickReplyContent(onBack = onClose)
        SettingsDetail.PERMISSIONS -> CallPermissionsContent(onBack = onClose)
        SettingsDetail.CALL_INTRO -> CallIntroPromptContent(onBack = onClose)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsContent(
    selected: SettingsDetail?,
    onOpen: (SettingsDetail) -> Unit,
    onBack: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val authState by ApiClient.auth.state.collectAsState()
    var textSizeStep by remember { mutableFloatStateOf(SettingsStore.getCallTextSizeStep(context).toFloat()) }
    var isSilenceInterventionTtsEnabled by remember {
        mutableStateOf(SettingsStore.isSilenceInterventionTtsEnabled(context))
    }
    var isComprehensionAutoAiCorrectionEnabled by remember {
        mutableStateOf(SettingsStore.isComprehensionAutoAiCorrectionEnabled(context))
    }
    val scrollState = rememberScrollState()

    // 글자 크기 단계에 따른 미리보기 폰트 사이즈 계산
    val previewFontSize = remember(textSizeStep) {
        when (textSizeStep.roundToInt()) {
            0 -> 14.sp
            1 -> 17.sp
            else -> 22.sp // 2단계일 때 확실히 커 보이도록 설정
        }
    }

    // 줄 간격도 글자 크기에 맞춰 자연스럽게 조정
    val previewLineHeight = remember(textSizeStep) {
        when (textSizeStep.roundToInt()) {
            0 -> 22.sp
            1 -> 26.sp
            else -> 32.sp
        }
    }

    LaunchedEffect(textSizeStep) {
        SettingsStore.setCallTextSizeStep(context, textSizeStep.toInt())
    }

    LaunchedEffect(isSilenceInterventionTtsEnabled) {
        SettingsStore.setSilenceInterventionTtsEnabled(context, isSilenceInterventionTtsEnabled)
    }

    LaunchedEffect(isComprehensionAutoAiCorrectionEnabled) {
        SettingsStore.setComprehensionAutoAiCorrectionEnabled(context, isComprehensionAutoAiCorrectionEnabled)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = LocalAppColors.current.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .readableWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScrollbar(scrollState)
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.Start
        ) {
            // --- Header ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "뒤로가기",
                        tint = LocalAppColors.current.textStrong
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = "설정",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp
                    )
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = 24.dp)
            ) {
                Spacer(modifier = Modifier.height(12.dp))

                // --- Text Size Slider Section ---
                Text(
                    text = "통화 중 글자 크기",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))

                // [수정됨] 설명 텍스트: 슬라이더 값에 따라 크기(previewFontSize)가 변경됨
                WordWrapText(
                    text = "통화 중 입력하는 텍스트를 보기 편한 크기로 설정해요",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = LocalAppColors.current.textDescription,
                        fontSize = previewFontSize, // 동적 폰트 크기 적용
                        fontWeight = FontWeight.Normal,
                        lineHeight = previewLineHeight
                    )
                )

                Spacer(modifier = Modifier.height(14.dp))

                // 슬라이더 라벨 (A ... A)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = "A", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = LocalAppColors.current.textStrong)
                    Text(text = "A", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = LocalAppColors.current.textStrong)
                }

                Spacer(modifier = Modifier.height(0.dp))

                // [수정됨] 슬라이더: 트랙에 세로 구분선(Tick) 추가
                val textSizeSliderState = remember { SliderState(textSizeStep, steps = 1, trackRange = 0f..2f) }
                textSizeSliderState.value = textSizeStep
                Slider(
                    state = textSizeSliderState,
                    onValueChange = { textSizeStep = it },
                    onValueChangeFinished = {
                        textSizeStep = textSizeStep.roundToInt().toFloat()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    // 1. 커스텀 썸 (손잡이)
                    thumb = {
                        Surface(
                            shape = CircleShape,
                            color = Color.White,
                            modifier = Modifier
                                .size(28.dp)
                                .shadow(elevation = 3.dp, shape = CircleShape)
                        ) {}
                    },
                    // 2. 커스텀 트랙 + 세로 막대기(Tick) 구현
                    track = { sliderState ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            // (1) 가로 얇은 선 (Rail)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(LocalAppColors.current.track) // 연한 회색 트랙
                            )

                            // (2) 세로 구분선 (Ticks) - 양쪽 끝과 가운데
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                // 시작점 Tick
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(12.dp) // 트랙보다 길게 설정
                                        .background(LocalAppColors.current.track)
                                )
                                // 중간점 Tick
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(12.dp)
                                        .background(LocalAppColors.current.track)
                                )
                                // 끝점 Tick
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(12.dp)
                                        .background(LocalAppColors.current.track)
                                )
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(8.dp))

                SettingsDivider()

                // --- Menu Items ---
                SettingsMenuRow(
                    title = "접속 코드",
                    description = when (authState) {
                        AuthState.REGISTERED -> "등록됨. 다시 등록하면 음성 클론을 새로 학습해야 해요"
                        AuthState.UNREGISTERED -> "등록하면 자막과 AI 기능을 쓸 수 있어요"
                        AuthState.REJECTED -> "다시 입력해야 자막과 AI 기능을 쓸 수 있어요"
                    },
                    titleFontSize = 15.sp,
                    selected = selected == SettingsDetail.ACCESS_CODE,
                    onClick = { onOpen(SettingsDetail.ACCESS_CODE) }
                )
                SettingsDivider()

                SettingsMenuRow(
                    title = "음성 클론",
                    description = "미리 등록한 목소리로 통화 중 입력한 문장을 읽어드려요",
                    titleFontSize = 15.sp,
                    descriptionFontWeight = FontWeight.Normal,
                    selected = selected == SettingsDetail.VOICE_CLONE,
                    onClick = { onOpen(SettingsDetail.VOICE_CLONE) }
                )
                SettingsDivider()

                SettingsMenuRow(
                    title = "내 번호 설정",
                    description = "상대방에게 표시될 내 전화번호를 입력해요",
                    selected = selected == SettingsDetail.MY_PHONE_NUMBER,
                    onClick = { onOpen(SettingsDetail.MY_PHONE_NUMBER) }
                )
                SettingsDivider()

                SettingsMenuRow(
                    title = "원클릭 답변",
                    description = "버튼 하나로 답장 문구를 보낼 수 있어요",
                    selected = selected == SettingsDetail.ONE_CLICK_REPLY,
                    onClick = { onOpen(SettingsDetail.ONE_CLICK_REPLY) }
                )
                SettingsDivider()

                SettingsMenuRow(
                    title = "통화 필수 권한",
                    description = null,
                    titleFontSize = 15.sp,
                    selected = selected == SettingsDetail.PERMISSIONS,
                    onClick = { onOpen(SettingsDetail.PERMISSIONS) }
                )
                SettingsDivider()

                SettingsMenuRow(
                    title = "통화 시작 안내 멘트",
                    description = "상대방이 전화를 받으면 AI 통화 중임을 알리는 멘트를 먼저 송출해요",
                    titleFontSize = 15.sp,
                    descriptionFontWeight = FontWeight.Normal,
                    selected = selected == SettingsDetail.CALL_INTRO,
                    onClick = { onOpen(SettingsDetail.CALL_INTRO) }
                )
                SettingsDivider()

                SettingsToggleRow(
                    title = "\"잠시만요\" TTS 재생",
                    description = "3초 이상 침묵이 유지되거나, 상대방이 되물을 경우 \"잠시만요\"를 상대방에게 전달해요.",
                    checked = isSilenceInterventionTtsEnabled,
                    onCheckedChange = { isSilenceInterventionTtsEnabled = it }
                )
                SettingsDivider()

                SettingsToggleRow(
                    title = "이해실패 AI 보정 자동 전환",
                    description = "이해 실패 감지 시 AI 보정 모드로 자동 전환해요.",
                    checked = isComprehensionAutoAiCorrectionEnabled,
                    onCheckedChange = { isComprehensionAutoAiCorrectionEnabled = it }
                )

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = LocalAppColors.current.divider,
        modifier = Modifier.padding(horizontal = 0.dp)
    )
}

@Composable
private fun SettingsMenuRow(
    title: String,
    description: String?,
    titleFontSize: androidx.compose.ui.unit.TextUnit = 16.sp,
    titleFontWeight: FontWeight = FontWeight.Medium,
    descriptionFontWeight: FontWeight? = null,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    val selectedColor = LocalAppColors.current.tabTrack
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 고른 항목의 바탕은 글자 줄을 맞춘 채 좌우로 12dp 넓게 칠한다.
            .drawBehind {
                if (selected) {
                    drawRoundRect(
                        color = selectedColor,
                        topLeft = Offset(-12.dp.toPx(), 4.dp.toPx()),
                        size = Size(size.width + 24.dp.toPx(), size.height - 8.dp.toPx()),
                        cornerRadius = CornerRadius(14.dp.toPx())
                    )
                }
            }
            .clickable(
                onClick = onClick,
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            )
            .padding(vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = titleFontWeight,
                    fontSize = titleFontSize,
                    color = LocalAppColors.current.textStrong
                )
            )
            if (description != null) {
                Spacer(modifier = Modifier.height(6.dp))
                WordWrapText(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = LocalAppColors.current.textHint,
                        fontSize = 13.sp,
                        fontWeight = descriptionFontWeight ?: FontWeight.Normal,
                        lineHeight = 19.sp
                    )
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = LocalAppColors.current.chevron,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun Modifier.verticalScrollbar(scrollState: ScrollState): Modifier {
    val density = LocalDensity.current
    val scrollbarColor = LocalAppColors.current.scrollbar
    val thumbWidthPx = with(density) { 3.dp.toPx() }
    val endPaddingPx = with(density) { 6.dp.toPx() }
    val minThumbHeightPx = with(density) { 36.dp.toPx() }
    val cornerPx = with(density) { 999.dp.toPx() }

    return this.drawWithContent {
        drawContent()
        val max = scrollState.maxValue
        if (max <= 0 || !scrollState.isScrollInProgress) return@drawWithContent

        val viewportHeight = size.height
        val contentHeight = viewportHeight + max
        val rawThumbHeight = (viewportHeight / contentHeight) * viewportHeight
        val thumbHeight = rawThumbHeight.coerceAtLeast(minThumbHeightPx).coerceAtMost(viewportHeight)
        val travel = (viewportHeight - thumbHeight).coerceAtLeast(0f)
        val progress = (scrollState.value.toFloat() / max.toFloat()).coerceIn(0f, 1f)

        drawRoundRect(
            color = scrollbarColor,
            topLeft = Offset(
                x = size.width - thumbWidthPx - endPaddingPx,
                y = travel * progress
            ),
            size = Size(thumbWidthPx, thumbHeight),
            cornerRadius = CornerRadius(cornerPx, cornerPx)
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) {
                onCheckedChange(!checked)
            }
            .padding(vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = LocalAppColors.current.textStrong
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            WordWrapText(
                text = description,
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = LocalAppColors.current.textHint,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 19.sp
                )
            )
        }

        Spacer(modifier = Modifier.width(16.dp))

        FilledSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            checkedTrackColor = LocalAppColors.current.accentSettings,
            uncheckedTrackColor = LocalAppColors.current.track
        )
    }
}
