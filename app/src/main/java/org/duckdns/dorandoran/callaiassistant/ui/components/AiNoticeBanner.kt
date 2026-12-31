package org.duckdns.dorandoran.callaiassistant.ui.components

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

/** 통화 중 자막이나 AI 기능을 쓸 수 없는 이유를 보여 준다. */
@Composable
fun AiNoticeBanner(notice: AiNotice, textScale: Float, modifier: Modifier = Modifier) {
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
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .semantics(mergeDescendants = isTablet) { liveRegion = LiveRegionMode.Polite }
    )
}
