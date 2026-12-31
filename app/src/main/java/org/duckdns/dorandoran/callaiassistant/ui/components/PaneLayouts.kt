package org.duckdns.dorandoran.callaiassistant.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** 가로가 긴 태블릿에서 조작판이 차지하는 폭의 비율 */
const val SIDE_PANEL_FRACTION = 0.46f

/**
 * 통화 화면의 세 부분을 놓는다. 위아래로 놓을 때는 머리말과 조작판의 높이를 정하고 남은 자리를 자막이 쓴다.
 * 놓는 방법만 바꾸므로 태블릿을 돌리거나 폴드를 접고 펴도 안의 상태가 남는다.
 */
@Composable
fun CallPanes(
    sideBySide: Boolean,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    caption: @Composable () -> Unit,
    panel: @Composable () -> Unit
) {
    Layout(contents = listOf(header, caption, panel), modifier = modifier) { (headers, captions, panels), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val panelWidth = if (sideBySide) (width * SIDE_PANEL_FRACTION).roundToInt() else width
        val captionWidth = if (sideBySide) width - panelWidth else width
        val top = headers.first().measure(Constraints(maxWidth = captionWidth, maxHeight = height))
        val controls = panels.first().measure(
            Constraints(maxWidth = panelWidth, maxHeight = if (sideBySide) height else (height - top.height).coerceAtLeast(0))
        )
        val captionHeight = (height - top.height - if (sideBySide) 0 else controls.height).coerceAtLeast(0)
        val middle = captions.first().measure(Constraints.fixed(captionWidth, captionHeight))
        layout(width, height) {
            top.place(0, 0)
            middle.place(0, top.height)
            if (sideBySide) controls.place(captionWidth, 0) else controls.place(0, top.height + captionHeight)
        }
    }
}

/** 텍스트 통화의 안내, 대화, 추천 답변, 입력줄을 놓는다. 가로가 긴 태블릿에서는 추천 답변과 입력줄이 오른쪽에 온다. */
@Composable
fun TypingPanes(
    sideBySide: Boolean,
    modifier: Modifier = Modifier,
    notice: @Composable () -> Unit,
    messages: @Composable () -> Unit,
    suggestions: @Composable () -> Unit,
    input: @Composable () -> Unit
) {
    Layout(
        contents = listOf(notice, messages, suggestions, input),
        modifier = modifier
    ) { (notices, messageList, suggestionList, inputs), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val inputWidth = if (sideBySide) (width * SIDE_PANEL_FRACTION).roundToInt() else width
        val messageWidth = if (sideBySide) width - inputWidth else width
        val bottom = inputs.first().measure(Constraints(maxWidth = inputWidth, maxHeight = height))
        val bodyHeight = (height - bottom.height).coerceAtLeast(0)
        val leftHeight = if (sideBySide) height else bodyHeight
        val top = notices.firstOrNull()?.measure(Constraints(maxWidth = messageWidth, maxHeight = leftHeight))
        val topHeight = top?.height ?: 0
        val replies = suggestionList.first().measure(
            Constraints(maxWidth = inputWidth, maxHeight = if (sideBySide) bodyHeight else (bodyHeight - topHeight).coerceAtLeast(0))
        )
        val messageHeight = (leftHeight - topHeight - if (sideBySide) 0 else replies.height).coerceAtLeast(0)
        val middle = messageList.first().measure(Constraints.fixed(messageWidth, messageHeight))
        layout(width, height) {
            top?.place(0, 0)
            middle.place(0, topHeight)
            if (sideBySide) replies.place(messageWidth, 0) else replies.place(0, topHeight + messageHeight)
            bottom.place(width - inputWidth, height - bottom.height)
        }
    }
}
