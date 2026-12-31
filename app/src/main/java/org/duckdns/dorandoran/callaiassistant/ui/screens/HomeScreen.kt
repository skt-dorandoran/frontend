package org.duckdns.dorandoran.callaiassistant.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalTabletLayout
import org.duckdns.dorandoran.callaiassistant.ui.theme.TabletLayout

/** 키패드와 전화 기록. 휴대폰에서는 탭으로 오가고, 태블릿에서는 왼쪽에 연락처 추천과 전화 기록, 오른쪽에 키패드를 함께 보인다. */
@Composable
fun HomeScreen(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
    initialPhoneNumber: String = "",
    lastCalledNumber: String? = null,
    onCallStarted: (String) -> Unit = {},
    onCallFromHistory: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenContactSearch: (String) -> Unit = {},
    banner: @Composable BoxScope.() -> Unit = {}
) {
    val isTablet = LocalTabletLayout.current != TabletLayout.NONE
    var found by remember { mutableStateOf(ContactSuggestions()) }
    Row(modifier = modifier.fillMaxSize()) {
        if (isTablet) {
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                ContactSuggestionList(found, onCallStarted, onOpenContactSearch)
                CallHistoryScreen(onCallNumber = onCallFromHistory, showTabs = false, modifier = Modifier.weight(1f))
            }
            VerticalDivider(color = LocalAppColors.current.divider)
        }
        Box(modifier = Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            if (isTablet || selectedTab == 0) {
                DialerScreen(
                    onOpenCallHistory = { onSelectTab(1) },
                    initialPhoneNumber = initialPhoneNumber,
                    lastCalledNumber = lastCalledNumber,
                    onCallStarted = onCallStarted,
                    onOpenSettings = onOpenSettings,
                    onOpenContactSearch = onOpenContactSearch,
                    showTabs = !isTablet,
                    onSuggestions = if (isTablet) ({ found = it }) else null,
                    modifier = if (isTablet) Modifier.heightIn(max = 880.dp) else Modifier
                )
                banner()
            } else {
                CallHistoryScreen(onCallNumber = onCallFromHistory, onOpenDialer = { onSelectTab(0) })
            }
        }
    }
}
