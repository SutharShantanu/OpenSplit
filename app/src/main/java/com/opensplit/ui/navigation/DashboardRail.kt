package com.opensplit.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import com.opensplit.R
import com.opensplit.ui.components.FabAction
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
    expandByDefault: Boolean,
    createActions: List<FabAction>,
    onSelect: (DashboardTab) -> Unit
) {
    // M3 Expressive rail: menu button, then the create FAB, then destinations; expanded by default on wide windows.
    val state = rememberWideNavigationRailState(
        if (expandByDefault) WideNavigationRailValue.Expanded else WideNavigationRailValue.Collapsed
    )
    val compactState = rememberWideNavigationRailState()
    val expanded = !shortWindow && state.targetValue == WideNavigationRailValue.Expanded
    val scope = rememberCoroutineScope()
    WideNavigationRail(
        state = if (shortWindow) compactState else state,
        arrangement = if (shortWindow) Arrangement.SpaceEvenly else Arrangement.Top,
        header = {
            Column(modifier = Modifier.padding(start = if (expanded) 16.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!shortWindow) {
                    IconButton(onClick = { scope.launch { state.toggle() } }) {
                        SymbolIcon(OpenSplitIcons.Menu, stringResource(if (expanded) R.string.rail_collapse else R.string.rail_expand))
                    }
                }
                if (createActions.isNotEmpty()) RailCreateFab(expanded, createActions)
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

/** The rail's create FAB: opens the same actions as the phone's FAB menu. */
@Composable
private fun RailCreateFab(expanded: Boolean, actions: List<FabAction>) {
    var open by remember { mutableStateOf(false) }
    // Collapsed rail is 96dp and the FAB 56dp: 20dp start inset centres it, and keeps it aligned when expanded.
    Box(Modifier.padding(start = 20.dp)) {
        ExtendedFloatingActionButton(
            modifier = Modifier.semantics { contentDescription = "Create" },
            onClick = { open = true },
            expanded = expanded,
            icon = { SymbolIcon(OpenSplitIcons.AddExpense, null) },
            text = { Text("Create") }
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = { Text(action.label) },
                    leadingIcon = { SymbolIcon(action.icon, null) },
                    onClick = { open = false; action.onClick() }
                )
            }
        }
    }
}
