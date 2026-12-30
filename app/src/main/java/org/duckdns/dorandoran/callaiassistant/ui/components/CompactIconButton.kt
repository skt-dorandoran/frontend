package org.duckdns.dorandoran.callaiassistant.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * 48dp보다 작게 보이는 버튼에 쓴다.
 * 클릭 영역을 모양대로 자르지 않아야 보이는 크기와 배치를 그대로 두고 주변 48dp까지 눌린다.
 */
@Composable
fun Modifier.compactClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier = clickable(
    interactionSource = null,
    indication = ripple(bounded = false, radius = 24.dp),
    enabled = enabled,
    role = Role.Button,
    onClick = onClick
)

@Composable
fun CompactIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier.compactClickable(enabled, onClick), contentAlignment = Alignment.Center) { content() }
}
