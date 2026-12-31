package org.duckdns.dorandoran.callaiassistant.ui.components

import androidx.compose.ui.unit.Density
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val MinEdge = 16.dp
private val MinBetween = 8.dp

/**
 * [top]은 위에서 [topPadding], [bottom]은 아래에서 [bottomPadding]만큼 띄워 놓는다.
 * 높이가 모자라 둘이 겹치게 되면 여백부터 줄이고, 그래도 모자라면 스크롤한다.
 */
@Composable
fun TopBottomLayout(
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
    top: @Composable () -> Unit,
    bottom: @Composable () -> Unit
) {
    BoxWithConstraints(modifier = modifier) {
        Layout(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .fillMaxWidth()
                .heightIn(min = maxHeight),
            content = {
                Box(contentAlignment = Alignment.Center) { top() }
                Box(contentAlignment = Alignment.Center) { bottom() }
            }
        ) { measurables, constraints ->
            val (upper, lower) = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
            val contentHeight = upper.height + lower.height
            val edge = MinEdge.roundToPx()
            val height = maxOf(constraints.minHeight, contentHeight + 2 * edge + MinBetween.roundToPx())
            val padding = topPadding.roundToPx() + bottomPadding.roundToPx()
            val room = height - contentHeight - MinBetween.roundToPx()
            val ratio = if (room >= padding) 1f else room / padding.toFloat()
            val upperY = (topPadding.roundToPx() * ratio).roundToInt()
            val lowerY = height - lower.height - (bottomPadding.roundToPx() * ratio).roundToInt()
            layout(constraints.maxWidth, height) {
                fun centerX(width: Int) = Alignment.CenterHorizontally.align(width, constraints.maxWidth, layoutDirection)
                upper.place(centerX(upper.width), upperY)
                lower.place(centerX(lower.width), lowerY)
            }
        }
    }
}

/** 남은 높이의 [fraction]을 차지하되, 내용에 [minHeight]가 필요하면 위에 [reserve]만 남기고 더 늘린다. */
fun Modifier.fractionHeight(fraction: Float, minHeight: Dp, reserve: Dp): Modifier = layout { measurable, constraints ->
    val available = constraints.maxHeight
    val height = maxOf((available * fraction).roundToInt(), minHeight.roundToPx())
        .coerceAtMost((available - reserve.roundToPx()).coerceAtLeast(0))
    val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** offset(y = -distance)와 같은 방식으로 반올림한 픽셀 수. */
fun Density.upwardPx(distance: Dp): Int = -(-distance).roundToPx()

/** 내용을 [distance]만큼 위로 올리고 그만큼 자리를 덜 차지한다. */
fun Modifier.pullUp(distance: Dp): Modifier = layout { measurable, constraints ->
    val shift = upwardPx(distance)
    val placeable = measurable.measure(constraints.copy(maxHeight = constraints.maxHeight + shift))
    layout(placeable.width, (placeable.height - shift).coerceAtLeast(0)) { placeable.place(0, -shift) }
}

fun Modifier.atMostRemaining(limit: (Int) -> Int): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxHeight = limit(constraints.maxHeight).coerceAtLeast(0)))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}
