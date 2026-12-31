package org.duckdns.dorandoran.callaiassistant.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalTabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.theme.TabletLayout

/**
 * 태블릿에서 낱말 중간이 아니라 띄어쓰기에서 줄을 바꾸고, 줄 길이를 고르게 맞춰 마지막 줄에 한두 글자만 남지 않게 한다.
 * 한글을 낱말 단위로 나누는 기능은 안드로이드 버전마다 달라 직접 계산한다. 휴대폰에서는 Text와 같다.
 * [wrapsOnPhone]이 true면 휴대폰에서도 띄어쓰기에서 줄을 바꾼다.
 * [mayAddLines]가 false면 낱말 단위로 나눌 때 줄이 늘어나는 경우 원래 줄바꿈을 쓴다.
 */
@Composable
fun WordWrapText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    mayAddLines: Boolean = true,
    wrapsOnPhone: Boolean = false,
    onTextLayout: (TextLayoutResult) -> Unit = {}
) {
    if (LocalTabletLayout.current == TabletLayout.NONE && !wrapsOnPhone) {
        Text(
            text = text, style = style, modifier = modifier, color = color,
            maxLines = maxLines, overflow = overflow, onTextLayout = onTextLayout
        )
        return
    }
    val measurer = rememberTextMeasurer()
    val merged = LocalTextStyle.current.merge(style)
    BoxWithConstraints(modifier = modifier, propagateMinConstraints = true) {
        val width = constraints.maxWidth
        val wrapped = remember(text, merged, width, maxLines, mayAddLines, measurer) {
            if (width == Constraints.Infinity) return@remember text
            val limit = if (mayAddLines) maxLines else measurer.measure(text, merged, constraints = Constraints(maxWidth = width)).lineCount
            measurer.wrapByWord(text, merged, width, limit)
        }
        Text(
            text = wrapped, style = style, color = color,
            maxLines = maxLines, overflow = overflow, onTextLayout = onTextLayout
        )
    }
}

/**
 * 주어진 높이에 다 들어갈 때까지 글자를 줄인다. 시스템 글자를 키우지 않았을 때의 [minSize]dp까지 줄여도 넘치면 스크롤한다.
 */
@Composable
fun FitHeightText(text: String, style: TextStyle, modifier: Modifier = Modifier, minSize: Float = 14f) {
    val measurer = rememberTextMeasurer()
    val merged = LocalTextStyle.current.merge(style)
    val smallest = minSize / LocalDensity.current.fontScale
    BoxWithConstraints(modifier = modifier) {
        val (width, height) = constraints.maxWidth to constraints.maxHeight
        val (fitted, fittedStyle) = remember(text, merged, width, height, smallest, measurer) {
            var size = merged.fontSize.value
            while (true) {
                val ratio = size / merged.fontSize.value
                val candidate = merged.copy(fontSize = size.sp, lineHeight = merged.lineHeight * ratio)
                val wrapped = measurer.wrapByWord(text, candidate, width, Int.MAX_VALUE)
                val isFit = measurer.measure(wrapped, candidate, constraints = Constraints(maxWidth = width)).size.height <= height
                if (isFit || size <= smallest) return@remember wrapped to candidate
                size = (size - 1f).coerceAtLeast(smallest)
            }
            @Suppress("UNREACHABLE_CODE")
            text to merged
        }
        Text(text = fitted, style = fittedStyle, modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()))
    }
}

private fun TextMeasurer.wrapByWord(text: String, style: TextStyle, width: Int, maxLines: Int): String {
    val wrapped = text.split('\n').joinToString("\n") { paragraph ->
        val words = Regex("\\S+").findAll(paragraph).map { it.range }.toList()
        if (words.size < 2) return@joinToString paragraph
        val line = measure(paragraph, style, softWrap = false, maxLines = 1)
        val edges = words.map { line.getHorizontalPosition(it.first, true) to line.getHorizontalPosition(it.last + 1, true) }
        // 줄을 나눈 뒤의 폭은 반올림으로 조금 달라질 수 있어 2px을 남긴다.
        val starts = balancedLineStarts(edges, width - 2f) ?: return@joinToString paragraph
        starts.indices.joinToString("\n") { i ->
            val last = starts.getOrElse(i + 1) { words.size } - 1
            paragraph.substring(words[starts[i]].first, words[last].last + 1)
        }
    }
    // 낱말 단위로 나누면 줄이 늘어 잘릴 때는 원래 줄바꿈을 쓴다.
    return if (wrapped.count { it == '\n' } + 1 > maxLines) text else wrapped
}

/**
 * 낱말의 좌우 위치([edges])로 각 줄의 첫 낱말 번호를 정한다. 줄 수를 늘리지 않는 가장 좁은 폭을 찾아 줄 길이를 맞춘다.
 * [width]보다 긴 낱말이 있으면 null이다.
 */
internal fun balancedLineStarts(edges: List<Pair<Float, Float>>, width: Float): List<Int>? {
    fun fill(limit: Float): List<Int>? {
        val starts = mutableListOf(0)
        edges.forEachIndexed { i, (left, right) ->
            if (right - left > limit) return null
            if (right - edges[starts.last()].first > limit) starts += i
        }
        return starts
    }
    var best = fill(width) ?: return null
    val count = best.size
    var low = 0f
    var high = width
    repeat(12) {
        val middle = (low + high) / 2
        val candidate = fill(middle)
        if (candidate != null && candidate.size == count) {
            best = candidate
            high = middle
        } else {
            low = middle
        }
    }
    return best
}
