package com.opensplit.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.opensplit.R
import com.opensplit.ui.components.SymbolIcon
import com.opensplit.ui.screens.DashboardTab
import com.opensplit.ui.theme.OpenSplitIcons
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DashboardRail(
    selected: DashboardTab,
    unread: Int,
    shortWindow: Boolean,
    onSelect: (DashboardTab) -> Unit
) {
    val state = rememberWideNavigationRailState()
    val compactState = rememberWideNavigationRailState()
    val expanded = !shortWindow && state.targetValue == WideNavigationRailValue.Expanded
    val scope = rememberCoroutineScope()
    WideNavigationRail(
        state = if (shortWindow) compactState else state,
        arrangement = if (shortWindow) Arrangement.SpaceEvenly else Arrangement.Top,
        header = if (shortWindow) null else {
            {
                IconButton(onClick = { scope.launch { state.toggle() } }) {
                    SymbolIcon(OpenSplitIcons.Menu, stringResource(if (expanded) R.string.rail_collapse else R.string.rail_expand))
                }
            }
        }
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            DashboardTab.entries.forEach { tab ->
                WideNavigationRailItem(
                    selected = tab == selected,
                    railExpanded = expanded,
                    onClick = { onSelect(tab) },
                    icon = {
                        BadgedBox(badge = {
                            if (tab == DashboardTab.ACTIVITY && unread > 0) Badge { Text(if (unread > 99) "99+" else unread.toString()) }
                        }) {
                            SymbolIcon(tab.icon, if (shortWindow) tab.label else null, filled = tab == selected)
                        }
                    },
                    label = if (shortWindow) null else { { Text(tab.label) } }
                )
            }
        }
    }
}
