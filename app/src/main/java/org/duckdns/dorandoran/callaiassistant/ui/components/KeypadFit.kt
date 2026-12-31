package org.duckdns.dorandoran.callaiassistant.ui.components

import org.duckdns.dorandoran.callaiassistant.ui.theme.largeFontScale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.times

private val KeyHeight = 66.dp
private val KeyGap = 19.dp
private val MinKeyGap = 4.dp
private const val MIN_KEY_SCALE = 48f / 66f
private const val MAX_KEY_SCALE = 1.3f

/** 숫자 키패드 네 줄의 크기. [scale]이 1이면 시안 치수(키 66dp, 간격 19dp) 그대로다. */
@Immutable
data class KeypadFit(val scale: Float, val gap: Dp) {
    val height: Dp get() = 4 * (scale * KeyHeight) + 3 * gap

    companion object {
        val Default = KeypadFit(1f, KeyGap)
        val MinHeight = KeypadFit(MIN_KEY_SCALE, MinKeyGap).height
    }
}

/**
 * [available] 높이에 들어가는 키패드 크기를 정한다.
 * 모자라면 간격, 키 순서로 줄이고, 시스템 글자가 크고 자리가 남으면 글자와 함께 키도 키운다.
 */
fun keypadFit(available: Dp, fontScale: Float): KeypadFit {
    if (available < KeypadFit.Default.height) {
        val gap = ((available - 4 * KeyHeight) / 3).coerceIn(MinKeyGap, KeyGap)
        val scale = ((available - 3 * gap) / (4 * KeyHeight)).coerceIn(MIN_KEY_SCALE, 1f)
        return KeypadFit(scale, gap)
    }
    val scale = ((available - 3 * KeyGap) / (4 * KeyHeight)).coerceIn(1f, fontScale.coerceIn(1f, MAX_KEY_SCALE))
    return KeypadFit(scale, KeyGap)
}

/** 시스템 글자 크기를 따르되 키 안에 들어가는 크기까지만 키운다. */
@Composable
fun KeypadFit.keyTextSize(size: TextUnit): TextUnit = with(LocalDensity.current) {
    // 줄 높이가 칸을 넘지 않게 4% 작게 잡는다.
    when {
        fontScale == 1f && scale == 1f -> size
        largeFontScale == 1f && scale == 1f -> size.value.dp.toSp()
        else -> min(size.toDp(), (size.value * scale * 0.96f).dp).toSp()
    }
}
