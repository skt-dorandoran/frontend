package org.duckdns.dorandoran.callaiassistant.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.Layout
import androidx.compose.runtime.remember
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalTabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.theme.TabletLayout
import org.duckdns.dorandoran.callaiassistant.auth.AiNotice

/** 안내 글 위아래의 여백 */
val NoticePadding = 10.dp

/** 통화 중 자막이나 AI 기능을 쓸 수 없는 이유를 보여 준다. */
@Composable
fun AiNoticeBanner(notice: AiNotice, textScale: Float, modifier: Modifier = Modifier, verticalPadding: Dp = NoticePadding) {
    // 태블릿에서는 글이 안쪽 요소에 있어 묶어야 화면 낭독기가 바뀐 안내를 읽는다.
    val isTablet = LocalTabletLayout.current != TabletLayout.NONE
    WordWrapText(
        text = notice.message,
        style = LocalTextStyle.current.copy(
            fontSize = 14.sp * textScale,
            lineHeight = 20.sp * textScale,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        ),
        color = LocalAppColors.current.textNotice,
        // 안내가 길어지면 자막 자리가 줄어든다.
        mayAddLines = false,
        modifier = modifier
            .fillMaxWidth()
            .background(LocalAppColors.current.notice, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = verticalPadding)
            .semantics(mergeDescendants = isTablet) { liveRegion = LiveRegionMode.Polite }
    )
}

/** 자리가 모자랄 때의 안내. 접으면 첫 문장만 한 줄로 보이고, 누르면 전체를 펴거나 다시 접는다. */
@Composable
fun FoldableAiNotice(
    notice: AiNotice,
    textScale: Float,
    isOpened: Boolean,
    onOpenedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    touchesUpward: Boolean = false
) {
    val color = LocalAppColors.current.textNotice
    val fontScale = LocalDensity.current.fontScale
    val style = LocalTextStyle.current.copy(fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    val touchHeight = LocalViewConfiguration.current.minimumTouchTargetSize.height
    val interaction = remember { MutableInteractionSource() }
    val message = if (isOpened) notice.message else notice.message.substringBefore(". ").removeSuffix(".") + "."
    Layout(
        // 아래로 넓힌 누르는 영역이 대화나 자막보다 먼저 눌리게 한다.
        modifier = Modifier.zIndex(1f).then(modifier).fillMaxWidth(),
        content = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(LocalAppColors.current.notice)
                .indication(interaction, LocalIndication.current)
                .animateContentSize()
                .clearAndSetSemantics {}
                .padding(horizontal = 14.dp, vertical = if (isOpened) NoticePadding else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isOpened) {
                WordWrapText(
                    text = message,
                    style = style.copy(fontSize = 14.sp * textScale, lineHeight = 20.sp * textScale),
                    color = color,
                    wrapsOnPhone = true,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    text = message,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = (10f / fontScale).sp, maxFontSize = 14.sp * textScale, stepSize = 0.25.sp),
                    style = style.copy(lineHeight = 20.sp / fontScale),
                    color = color,
                    modifier = Modifier.weight(1f)
                )
            }
            Icon(
                imageVector = if (isOpened) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = color,
                modifier = Modifier.padding(start = 4.dp).size(16.dp)
            )
        }
        Box(
            modifier = Modifier
                .clickable(interactionSource = interaction, indication = null) { onOpenedChange(!isOpened) }
                .semantics {
                    text = AnnotatedString(message)
                    liveRegion = LiveRegionMode.Polite
                    foldState(isOpened, onOpenedChange)
                }
        )
        }
    ) { (shown, touch), constraints ->
        // 보이는 높이는 그대로 두고 누르는 영역만 아래나 위로 48dp까지 넓힌다.
        val row = shown.measure(constraints.copy(minHeight = 0))
        val target = touch.measure(Constraints.fixed(row.width, maxOf(row.height, touchHeight.roundToPx())))
        layout(row.width, row.height) {
            row.place(0, 0)
            target.place(0, if (touchesUpward) row.height - target.height else 0)
        }
    }
}

/** 화면 낭독기에 접힘과 펼쳐짐을 알리고 펴거나 접는 동작을 준다. */
fun SemanticsPropertyReceiver.foldState(isOpened: Boolean, onOpenedChange: (Boolean) -> Unit) {
    stateDescription = if (isOpened) "펼쳐짐" else "접힘"
    if (isOpened) {
        collapse { onOpenedChange(false); true }
    } else {
        expand { onOpenedChange(true); true }
    }
}
