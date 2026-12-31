package org.duckdns.dorandoran.callaiassistant.ui.screens

import org.duckdns.dorandoran.callaiassistant.ui.theme.TabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalTabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.components.atMostRemaining
import androidx.compose.ui.text.style.TextOverflow
import org.duckdns.dorandoran.callaiassistant.ui.theme.largeFontScale
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.PaddingValues
import org.duckdns.dorandoran.callaiassistant.ui.components.keyTextSize
import org.duckdns.dorandoran.callaiassistant.ui.components.keypadFit
import org.duckdns.dorandoran.callaiassistant.ui.components.KeypadFit
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.media.AudioManager
import android.media.ToneGenerator
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors
import org.duckdns.dorandoran.callaiassistant.R
import org.duckdns.dorandoran.callaiassistant.data.CallLogRepository
import org.duckdns.dorandoran.callaiassistant.data.CallLogRepository.ContactMatch
import org.duckdns.dorandoran.callaiassistant.util.formatPhoneNumberByRule
import org.duckdns.dorandoran.callaiassistant.util.rememberContactsVersion

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DialerScreen(
    modifier: Modifier = Modifier,
    initialPhoneNumber: String = "",
    lastCalledNumber: String? = null,
    onCallStarted: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenContactSearch: (String) -> Unit = {},
    onOpenCallHistory: () -> Unit = {},
    showTabs: Boolean = true,
    // 연락처 추천을 다른 칸에 보일 때 쓴다. 비어 있으면 번호 아래에 첫 번째 추천을 보인다.
    onSuggestions: ((ContactSuggestions) -> Unit)? = null,
) {
    var phoneNumber by remember(initialPhoneNumber) { mutableStateOf(initialPhoneNumber) }
    var showLastCalledNumber by remember { mutableStateOf(false) }
    var latestCallNumber by remember(lastCalledNumber) {
        mutableStateOf(
            lastCalledNumber
                ?.filter { it.isDigit() || it == '+' }
                ?.ifBlank { null }
        )
    }
    val context = LocalContext.current
    val colors = LocalAppColors.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val contactsVersion = rememberContactsVersion(context)
    var resumeTick by remember { mutableLongStateOf(0L) }

    val toneGenerator = remember { ToneGenerator(AudioManager.STREAM_DTMF, 80) }
    val repository = remember { CallLogRepository(context) }
    var contactMatches by remember { mutableStateOf<List<ContactMatch>>(emptyList()) }
    var contactTotalCount by remember { mutableIntStateOf(0) }

    val pretendardFont = try {
        FontFamily(Font(R.font.pretendard_medium, FontWeight.Medium))
    } catch (_: Exception) {
        FontFamily.Default
    }
    val headerWidth = 276.dp
    val keypadWidth = 272.dp
    val keypadColumnShift = 13.dp

    DisposableEffect(Unit) {
        onDispose { toneGenerator.release() }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick = System.currentTimeMillis()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(resumeTick, lastCalledNumber) {
        val latestFromLog = repository.getLatestCallPhoneNumber()
        // 앱이 저장한 최신 번호(lastCalledNumber)가 있으면 그것을 우선한다.
        if (lastCalledNumber.isNullOrBlank() && !latestFromLog.isNullOrBlank()) {
            latestCallNumber = latestFromLog
        }
    }

    val effectiveLastCalledNumber = lastCalledNumber
            ?.filter { it.isDigit() || it == '+' }
            ?.ifBlank { null }
        ?: latestCallNumber

    fun materializeLastCalledIfNeeded(): String {
        if (!showLastCalledNumber) return phoneNumber
        val last = effectiveLastCalledNumber.orEmpty()
        phoneNumber = last
        showLastCalledNumber = false
        return phoneNumber
    }

    LaunchedEffect(phoneNumber, showLastCalledNumber, contactsVersion, resumeTick) {
        if (showLastCalledNumber || phoneNumber.isBlank()) {
            contactMatches = emptyList()
            contactTotalCount = 0
        } else {
            val (matches, total) = repository.searchContacts(phoneNumber, 3)
            contactMatches = matches
            contactTotalCount = total
        }
        onSuggestions?.invoke(ContactSuggestions(phoneNumber, contactMatches, contactTotalCount))
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        val density = LocalDensity.current
        val headerHeight = with(density) { maxOf(43.dp, 30.sp.toDp() * 1.25f) }
        val numberHeight = with(density) { maxOf(34.dp, 28.sp.toDp() * 1.2f) }
        // 위아래 여백, 헤더, 번호, 통화 버튼, 탭을 뺀 높이가 키패드와 그 둘레 간격의 몫이다.
        // 번호와 연락처 추천이 들어갈 자리는 늘 비워, 번호를 누르는 동안 추천이 잘리거나 키가 움직이지 않게 한다.
        val room = maxHeight - 52.dp - headerHeight - 73.dp - 47.dp
        val isShort = room - maxOf(44.dp, numberHeight) - 60.dp < 387.dp
        val matchHeight = with(density) { if (isShort) maxOf(48.dp, 28.sp.toDp()) else maxOf(60.dp, 28.sp.toDp() + 16.dp) }
        val keypadArea = room - (if (isShort) numberHeight else maxOf(44.dp, numberHeight)) - matchHeight
        val matchPadding = PaddingValues(horizontal = 12.dp, vertical = if (isShort) 0.dp else 4.dp)
        val gapScale = ((keypadArea - 228.dp) / 159.dp).coerceIn(0f, 1f)
        fun gap(normal: Dp) = 8.dp + (normal - 8.dp) * gapScale
        val gaps = gap(24.dp) + gap(18.dp) + gap(24.dp)
        val fit = keypadFit(keypadArea - gaps, density.largeFontScale)
        val needsScroll = keypadArea < KeypadFit.MinHeight + 24.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (needsScroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(top = 28.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. 헤더 (고정) - 피그마 치수인 289dp로 복구 완료
            Row(
                modifier = Modifier
                    .width(headerWidth)
                    .height(headerHeight),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "T.mate",
                    style = TextStyle(
                        fontSize = 30.sp,
                        fontFamily = pretendardFont,
                        fontWeight = FontWeight(700),
                        color = colors.textTitle
                    )
                )
                // IconButton의 기본 패딩이 레이아웃을 왜곡하는 것을 막기 위해 Box로 교체
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { onOpenSettings() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.setting),
                        contentDescription = "설정",
                        tint = colors.textBrand,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // 2 & 3. 번호 표시 및 검색 결과
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (needsScroll) Modifier else Modifier.weight(1f)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (showLastCalledNumber && effectiveLastCalledNumber != null) {
                        formatPhoneNumber(effectiveLastCalledNumber.orEmpty())
                    } else if (phoneNumber.isBlank()) {
                        ""
                    } else {
                        formatPhoneNumber(phoneNumber)
                    },
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 28.sp),
                    style = TextStyle(
                        fontSize = 28.sp,
                        lineHeight = 22.sp,
                        fontFamily = pretendardFont,
                        fontWeight = FontWeight(900),
                        color = colors.textStrong,
                        textAlign = TextAlign.Center,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (isShort) numberHeight else 44.dp)
                        .wrapContentHeight(Alignment.CenterVertically)
                )

                if (!showLastCalledNumber && effectiveLastCalledNumber != null && phoneNumber.isBlank()) {
                    Text(
                        text = "마지막 통화: ${formatPhoneNumber(effectiveLastCalledNumber)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = matchHeight),
                    contentAlignment = Alignment.Center
                ) {
                    if (onSuggestions != null) {
                        // 추천은 왼쪽 칸에 나온다. 자리는 비워 두어 접고 펼 때 키가 움직이지 않게 한다.
                    } else if (contactMatches.isNotEmpty()) {
                        val match = contactMatches.first()
                        TextButton(onClick = { onCallStarted(match.number) }, contentPadding = matchPadding) {
                            Text(
                                text = "${match.name} ",
                                maxLines = if (density.largeFontScale > 1f) 1 else 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                                style = TextStyle(
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textTitle
                                )
                            )
                            Text(
                                text = buildHighlightedNumber(
                                    formatPhoneNumber(match.number),
                                    phoneNumber.filter { it.isDigit() },
                                    colors.textMatch
                                ),
                                softWrap = false,
                                style = TextStyle(
                                    fontSize = 14.sp,
                                    color = colors.textDescription
                                )
                            )
                        }
                    } else if (contactTotalCount > 0) {
                        TextButton(onClick = { onOpenContactSearch(phoneNumber) }, contentPadding = matchPadding) {
                            Text("검색 결과 ${contactTotalCount}건 보기 >")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(gap(24.dp)))

            // 4. 키패드
            Column(
                modifier = Modifier
                    .width(keypadWidth)
                    .offset(y = 2.dp)
                    .wrapContentHeight(),
                verticalArrangement = Arrangement.spacedBy(fit.gap),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val dialPad = listOf(
                    listOf(DialPadKey("1", "ㄱㅋ", ".QZ"), DialPadKey("2", "ㄴ", "ABC"), DialPadKey("3", "ㄷㅌ", "DEF")),
                    listOf(DialPadKey("4", "ㄹ", "GHI"), DialPadKey("5", "ㅁ", "JKL"), DialPadKey("6", "ㅂㅍ", "NMO")),
                    listOf(DialPadKey("7", "ㅅ", "PRS"), DialPadKey("8", "ㅇ", "TUV"), DialPadKey("9", "ㅈㅊ", "WXY")),
                    listOf(DialPadKey("*", ",", ""), DialPadKey("0", "ㅎ", "+"), DialPadKey("#", ";", ""))
                )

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

                            DialPadButton(
                                digit = key.digit,
                                hangul = key.hangul,
                                latin = key.latin,
                                fit = fit,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(66.dp * fit.scale)
                                    .offset(x = horizontalShift),
                                onClick = {
                                    materializeLastCalledIfNeeded()
                                    if (key.digit.length == 1) {
                                        digitToTone(key.digit[0])?.let { tone ->
                                            try { toneGenerator.startTone(tone, 120) } catch (_: Throwable) {}
                                        }
                                    }
                                    if (phoneNumber.length < 11) {
                                        phoneNumber += key.digit
                                    }
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(gap(18.dp)))

            // 5. 하단 영역 (통화 버튼 + 토글 바)
            Column(
                modifier = Modifier.offset(y = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(gap(24.dp))
            ) {
                Row(
                    modifier = Modifier.width(271.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Spacer(modifier = Modifier.size(72.dp))

                    CallButton(
                        onClick = {
                            when {
                                phoneNumber.isBlank() && effectiveLastCalledNumber != null && !showLastCalledNumber -> {
                                    showLastCalledNumber = true
                                }
                                showLastCalledNumber && effectiveLastCalledNumber != null -> {
                                    onCallStarted(effectiveLastCalledNumber)
                                    showLastCalledNumber = false
                                }
                                phoneNumber.isNotBlank() -> {
                                    onCallStarted(phoneNumber)
                                }
                            }
                        }
                    )

                    if (phoneNumber.isNotEmpty() || showLastCalledNumber) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .combinedClickable(
                                    onClick = {
                                        if (showLastCalledNumber) {
                                            val last = materializeLastCalledIfNeeded()
                                            if (last.isNotEmpty()) {
                                                phoneNumber = last.dropLast(1)
                                            }
                                        } else if (phoneNumber.isNotEmpty()) {
                                            phoneNumber = phoneNumber.dropLast(1)
                                        }
                                    },
                                    onLongClick = {
                                        phoneNumber = ""
                                        showLastCalledNumber = false
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.backspace),
                                contentDescription = "삭제",
                                tint = Color.Unspecified
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(72.dp))
                    }
                }

                if (showTabs) {
                    // (2) 하단 토글 바
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(47.dp)
                                .background(color = colors.tabTrack, shape = RoundedCornerShape(size = 23.dp))
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // 최근 기록 (Inactive)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(39.dp)
                                    .clip(RoundedCornerShape(23.dp))
                                    .clickable { onOpenCallHistory() },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "최근 기록",
                                    style = TextStyle(
                                        fontSize = 15.sp,
                                        fontFamily = pretendardFont,
                                        fontWeight = FontWeight(500),
                                        color = colors.textMuted,
                                        textAlign = TextAlign.Center,
                                    )
                                )
                            }

                            // 키패드 (Active)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(39.dp)
                                    .shadow(
                                        elevation = 24.dp,
                                        spotColor = Color(0x33959DA5),
                                        ambientColor = Color(0x33959DA5),
                                        shape = RoundedCornerShape(size = 23.dp)
                                    )
                                    .background(color = colors.tabSelected, shape = RoundedCornerShape(size = 23.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "키패드",
                                    style = TextStyle(
                                        fontSize = 15.sp,
                                        fontFamily = pretendardFont,
                                        fontWeight = FontWeight(500),
                                        color = colors.textTitle,
                                        textAlign = TextAlign.Center,
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ▼▼▼ 하위 컴포넌트 및 유틸리티 함수들 ▼▼▼

@Composable
private fun DialPadButton(
    digit: String,
    hangul: String,
    latin: String,
    fit: KeypadFit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val pretendard = try {
        FontFamily(Font(R.font.pretendard_medium, FontWeight.Medium))
    } catch (_: Exception) { FontFamily.Default }

    val digitColor = LocalAppColors.current.textStrong

    Box(
        modifier = modifier.clickable(onClick = onClick),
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
                    text = digit,
                    style = TextStyle(
                        fontSize = fit.keyTextSize(32.sp),
                        fontFamily = pretendard,
                        fontWeight = FontWeight(650),
                        color = digitColor,
                        textAlign = TextAlign.Center
                    ),
                    modifier = when (digit) {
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
                if (hangul.isNotBlank()) {
                    Text(
                        text = hangul,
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
                            .offset(y = if (hangul == ";") 4.dp * fit.scale else 0.dp)
                    )
                }
                Text(
                    text = latin.ifBlank { " " },
                    style = TextStyle(
                        fontSize = fit.keyTextSize(11.sp),
                        fontFamily = pretendard,
                        fontWeight = FontWeight(500),
                        color = if (latin.isBlank()) Color.Transparent else digitColor,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.height(13.dp * fit.scale)
                )
            }
        }
    }
}

private data class DialPadKey(val digit: String, val hangul: String, val latin: String)

fun Modifier.figmaDropShadow(
    color: Color = Color(0xFF959DA5),
    alpha: Float = 0.1f, // 투명도 20%
    blurRadius: Dp = 24.dp, // 흐림 24
    offsetX: Dp = 0.dp, // X 0
    offsetY: Dp = 8.dp, // Y 8
) = this.drawBehind {
    val shadowColor = color.copy(alpha = alpha).toArgb()
    val transparentColor = color.copy(alpha = 0f).toArgb()

    drawIntoCanvas { canvas ->
        val paint = Paint()
        val frameworkPaint = paint.nativePaint
        frameworkPaint.color = transparentColor

        frameworkPaint.setShadowLayer(
            blurRadius.toPx(),
            offsetX.toPx(),
            offsetY.toPx(),
            shadowColor
        )

        canvas.drawCircle(
            center = center,
            radius = size.width / 2,
            paint = paint
        )
    }
}

@Composable
private fun CallButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .figmaDropShadow()
            .size(73.dp)
            .background(color = LocalAppColors.current.box, shape = CircleShape)
            .border(width = 1.dp, color = LocalAppColors.current.callButtonBorder, shape = CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(id = R.drawable.phone_icon),
            contentDescription = "통화",
            tint = Color(0xFF5BC774),
            modifier = Modifier.size(32.dp)
        )
    }
}

/** 누른 번호로 찾은 연락처 */
data class ContactSuggestions(
    val query: String = "",
    val matches: List<ContactMatch> = emptyList(),
    val total: Int = 0
)

/** 태블릿 왼쪽 칸의 연락처 추천. 전화 기록 항목과 같은 카드로 보인다. */
@Composable
internal fun ContactSuggestionList(
    suggestions: ContactSuggestions,
    onCallNumber: (String) -> Unit,
    onOpenContactSearch: (String) -> Unit
) {
    if (suggestions.matches.isEmpty()) return
    val colors = LocalAppColors.current
    // 가로에서는 높이가 낮아 추천에 자리를 더 준다. 결과 전체 보기는 스크롤하지 않아도 보이게 목록 밖에 둔다.
    val share = if (LocalTabletLayout.current == TabletLayout.SIDE_BY_SIDE) 7 else 6
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .atMostRemaining { height -> height * share / 10 }
            .padding(start = 16.dp, end = 16.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
    Column(
        modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "연락처 검색 결과",
            style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground),
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)
        )
        suggestions.matches.forEach { match ->
            Card(
                onClick = { onCallNumber(match.number) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = match.name,
                            maxLines = if (LocalDensity.current.largeFontScale > 1f) 3 else 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textTitle
                        )
                        Text(
                            text = buildHighlightedNumber(
                                formatPhoneNumber(match.number),
                                suggestions.query.filter { it.isDigit() },
                                colors.textMatch
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textDescription
                        )
                    }
                    Icon(
                        painter = painterResource(id = R.drawable.phone_icon),
                        contentDescription = "통화",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
        if (suggestions.total > suggestions.matches.size) {
            TextButton(onClick = { onOpenContactSearch(suggestions.query) }) {
                Text("검색 결과 ${suggestions.total}건 보기 >")
            }
        }
    }
}

private fun formatPhoneNumber(number: String): String {
    return formatPhoneNumberByRule(number)
}

private fun buildHighlightedNumber(text: String, queryDigits: String, matchColor: Color): AnnotatedString {
    if (queryDigits.isBlank()) return AnnotatedString(text)
    val digitsOnly = text.filter { it.isDigit() }
    val startIndex = digitsOnly.indexOf(queryDigits)
    if (startIndex < 0) return AnnotatedString(text)
    val endIndex = startIndex + queryDigits.length

    return buildAnnotatedString {
        var digitIndex = 0
        text.forEach { ch ->
            val isDigit = ch.isDigit()
            val inMatch = isDigit && digitIndex in startIndex until endIndex
            if (inMatch) {
                pushStyle(SpanStyle(color = matchColor))
                append(ch)
                pop()
            } else {
                append(ch)
            }
            if (isDigit) digitIndex++
        }
    }
}

private fun digitToTone(digit: Char): Int? {
    return when (digit) {
        '0' -> ToneGenerator.TONE_DTMF_0
        '1' -> ToneGenerator.TONE_DTMF_1
        '2' -> ToneGenerator.TONE_DTMF_2
        '3' -> ToneGenerator.TONE_DTMF_3
        '4' -> ToneGenerator.TONE_DTMF_4
        '5' -> ToneGenerator.TONE_DTMF_5
        '6' -> ToneGenerator.TONE_DTMF_6
        '7' -> ToneGenerator.TONE_DTMF_7
        '8' -> ToneGenerator.TONE_DTMF_8
        '9' -> ToneGenerator.TONE_DTMF_9
        '*' -> ToneGenerator.TONE_DTMF_S
        '#' -> ToneGenerator.TONE_DTMF_P
        else -> null
    }
}
