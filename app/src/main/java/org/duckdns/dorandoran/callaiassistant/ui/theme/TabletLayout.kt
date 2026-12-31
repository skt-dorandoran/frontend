package org.duckdns.dorandoran.callaiassistant.ui.theme

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class TabletLayout {
    /** 폭 600dp 미만. 412x915dp 기준 휴대폰 배치 */
    NONE,

    /** 세로가 긴 태블릿과 펼친 폴드. 자막과 조작판을 위아래로 둔다. */
    STACKED,

    /** 가로가 긴 태블릿. 자막과 조작판을 좌우로 둔다. */
    SIDE_BY_SIDE
}

internal fun tabletLayout(width: Dp, height: Dp): TabletLayout = when {
    width < TabletMinWidth -> TabletLayout.NONE
    width > height -> TabletLayout.SIDE_BY_SIDE
    else -> TabletLayout.STACKED
}

val LocalTabletLayout = compositionLocalOf { TabletLayout.NONE }

/** 설정의 오른쪽 상세 칸 안에서 그리는지. 이때는 뒤로가기 버튼과 뒤로 동작을 목록에 맡긴다. */
val LocalInDetailPane = compositionLocalOf { false }

/** 넓은 화면에서 글과 버튼이 지나치게 길어지지 않게 가운데로 모은다. 휴대폰에서는 달라지는 것이 없다. */
fun Modifier.readableWidth(max: Dp = 600.dp): Modifier =
    wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max).fillMaxWidth()

/** 태블릿 자막은 휴대폰의 1.6배다. 큰 태블릿에서는 화면 배율이 더해져 약 2배가 된다. 시스템 글자를 이미 키웠으면 0.3배만큼 줄인다. */
fun Density.tabletCaptionScale(layout: TabletLayout): Float =
    if (layout == TabletLayout.NONE) 1f else 1.6f - 0.3f * (fontScale - 1f).coerceIn(0f, 1f)

/** 텍스트 통화에서는 말풍선이 자막이다. 여러 줄을 함께 읽으므로 1.25배만 키우고, 큰 태블릿에서는 화면 배율이 더해져 약 1.6배가 된다. */
fun Density.tabletBubbleScale(layout: TabletLayout): Float =
    if (layout == TabletLayout.NONE) 1f else 1.25f - 0.15f * (fontScale - 1f).coerceIn(0f, 1f)

/** 태블릿의 추천 답변, 빠른 문구, 입력칸 글자는 16sp다. 시스템 글자를 이미 키웠으면 대화가 보일 자리를 남기려고 휴대폰 크기인 14sp까지 줄인다. */
fun Density.tabletInputTextStyle(base: TextStyle): TextStyle {
    val size = 16f - 2f * (fontScale - 1f).coerceIn(0f, 1f)
    return base.copy(fontSize = size.sp, lineHeight = (size * 1.45f).sp)
}

/** 휴대폰은 매니페스트의 세로 고정을 그대로 쓰고, 가장 짧은 변이 600dp 이상일 때만 돌릴 수 있게 한다. */
@Composable
internal fun TabletRotation() {
    val activity = LocalActivity.current ?: return
    val isLarge = LocalConfiguration.current.smallestScreenWidthDp >= TabletMinWidth.value
    SideEffect {
        val wanted = if (isLarge) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (activity.requestedOrientation != wanted) activity.requestedOrientation = wanted
    }
}
