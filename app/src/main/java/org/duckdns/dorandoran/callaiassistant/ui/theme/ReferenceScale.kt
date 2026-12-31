package org.duckdns.dorandoran.callaiassistant.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** 이 폭부터는 태블릿으로 본다. */
val TabletMinWidth = 600.dp

/** 모든 휴대폰 화면의 기준은 412x915dp다. */
private val ReferenceWidth = 412.dp

/** 기준 화면의 요소가 간격만 줄여서 모두 들어가는 가장 낮은 높이. 이보다 짧은 화면은 전체를 줄인다. */
private val ReferenceMinHeight = 800.dp

/** 분할 화면처럼 아주 낮은 창에서 버튼과 글자가 지나치게 작아지지 않게 하는 하한. */
private const val MIN_SCALE = 0.7f

/** 글자는 기준 화면의 90%보다 작게 줄이지 않는다. 자막(19.6sp)은 17.6sp, 본문(14sp)은 12.6sp가 하한이다. */
private const val MIN_TEXT_SCALE = 0.9f

/** 태블릿 배치를 맞춘 크기. 이보다 짧은 변과 긴 변이 모두 크면 그만큼 키워 빈 자리를 줄인다. */
private val TabletShortSide = 615.dp
private val TabletLongSide = 960.dp
private const val MAX_TABLET_SCALE = 1.3f

/** 큰 태블릿의 배율. 시스템 글자를 이미 키웠으면 내용이 보일 자리를 남기려고 절반만 키운다. */
internal fun tabletScale(width: Dp, height: Dp, fontScale: Float = 1f): Float {
    val scale = min(minOf(width, height) / TabletShortSide, maxOf(width, height) / TabletLongSide).coerceIn(1f, MAX_TABLET_SCALE)
    return 1f + (scale - 1f) * (1f - 0.5f * (fontScale - 1f).coerceIn(0f, 1f))
}

/** 기준 화면에 대한 배율. 기준과 거의 같은 폭에서는 1로 두어 지금 모습을 그대로 유지한다. */
internal fun referenceScale(width: Dp, height: Dp, fontScale: Float = 1f): Float {
    if (width <= 0.dp || height <= 0.dp) return 1f
    if (width >= TabletMinWidth) return tabletScale(width, height, fontScale)
    val scale = max(min(width / ReferenceWidth, height / ReferenceMinHeight), MIN_SCALE)
    return if (abs(scale - 1f) < 0.01f) 1f else scale
}

/**
 * 사용자가 고른 글자 크기에, 화면을 줄여도 글자를 덜 줄이는 보정을 곱한다.
 * 글자를 이미 키운 사용자에게는 보정을 점점 줄여 2배에서 없앤다. 겹쳐 곱하면 작은 화면에서 버튼이 밀려난다.
 */
internal fun referenceDensity(base: Density, scale: Float): Density {
    if (scale == 1f) return base
    val boost = max(1f, MIN_TEXT_SCALE / scale) - 1f
    return Density(base.density * scale, base.fontScale * (1f + boost * (2f - base.fontScale).coerceIn(0f, 1f)))
}

/**
 * [content]를 412x915dp 기준 화면과 같은 비율로 그린다. 시스템 바와 키보드 여백은 픽셀로 전달되므로 실제 크기를 유지한다.
 * 배율이 1이어도 같은 자리에서 그려야 접고 펼 때 통화와 입력 상태가 남는다.
 */
@Composable
fun ReferenceScale(content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val scale = with(base) { referenceScale(window.width.toDp(), window.height.toDp(), base.fontScale) }
    val density = remember(base, scale) { referenceDensity(base, scale) }
    val tablet = with(base) { tabletLayout(window.width.toDp(), window.height.toDp()) }
    val viewConfiguration = LocalViewConfiguration.current
    // 모양은 줄어도 누르는 영역은 실제 48dp를 유지한다.
    val scaledViewConfiguration = remember(viewConfiguration, scale) {
        if (scale == 1f) {
            viewConfiguration
        } else {
            object : ViewConfiguration by viewConfiguration {
                override val minimumTouchTargetSize: DpSize get() = viewConfiguration.minimumTouchTargetSize / scale
            }
        }
    }
    TabletRotation()
    CompositionLocalProvider(
        LocalTabletLayout provides tablet,
        LocalSmallPhone provides (scale < 0.85f),
        LocalDensity provides density,
        LocalViewConfiguration provides scaledViewConfiguration,
        content = content
    )
}

/** 기준 화면의 85%보다 작게 줄여 그리는 휴대폰이나 분할 화면인지. 안내와 자막이 함께 들어가지 않을 수 있다. */
val LocalSmallPhone = compositionLocalOf { false }

/** 배율이 적용된 단위로 잰 창 높이 */
@Composable
fun windowHeight(): Dp {
    val height = LocalWindowInfo.current.containerSize.height
    return with(LocalDensity.current) { height.toDp() }
}

/** 큰 글자용 배치로 바꿀지 정하는 배율. 화면을 줄이면서 생기는 보정(최대 1.17)은 큰 글자로 보지 않는다. */
val Density.largeFontScale: Float get() = if (fontScale <= 1.2f) 1f else fontScale
