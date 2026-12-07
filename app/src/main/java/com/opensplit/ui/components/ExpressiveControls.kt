package com.opensplit.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTheme
import com.opensplit.ui.theme.Symbol

/**
 * Single-choice connected button group (M3 Expressive): equal-width toggle buttons whose outer
 * corners stay round and inner corners square, and the selected one morphs fully round.
 * Use for 2–4 mutually exclusive options such as a period or a mode.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConnectedChoiceGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    icons: List<Symbol?> = emptyList()
) {
    if (LocalDensity.current.fontScale >= 1.5f) {
        ChoiceToggleRow(options, selectedIndex, onSelect, modifier.fillMaxWidth())
        return
    }
    Row(
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        options.forEachIndexed { i, label ->
            val segmentWeight = label.length.coerceAtLeast(6).toFloat()
            ToggleButton(
                checked = i == selectedIndex,
                onCheckedChange = { onSelect(i) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                modifier = Modifier.weight(segmentWeight).fillMaxHeight().heightIn(min = 48.dp).semantics {
                    role = Role.RadioButton
                    selected = i == selectedIndex
                }
            ) {
                icons.getOrNull(i)?.let {
                    SymbolIcon(it, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Single choice among many options (or long labels) as wrapping outlined toggle buttons; the
 * selected one fills and morphs. Use [ConnectedChoiceGroup] when 2–3 short options fit one row.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ChoiceToggleRow(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEachIndexed { i, label ->
            androidx.compose.material3.OutlinedToggleButton(
                checked = i == selectedIndex,
                onCheckedChange = { onSelect(i) },
                colors = androidx.compose.material3.ToggleButtonDefaults.colors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.semantics { role = Role.RadioButton; selected = i == selectedIndex }
            ) { Text(label) }
        }
    }
}

/** M3 Switch with an expressive check icon in its thumb when checked. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors()
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        thumbContent = if (checked) {
            { SymbolIcon(OpenSplitIcons.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
        } else null
    )
}

/** Shape-morphing indicator sized for a button or a status line, in place of a small spinner. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InlineLoadingIndicator(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    LoadingIndicator(modifier = modifier.size(24.dp), color = color)
}

/** One entry in [ActionFabMenu]. */
data class FabAction(val label: String, val icon: Symbol, val onClick: () -> Unit)

/**
 * FAB that expands into labelled actions (M3 Expressive FAB menu). The button morphs from a
 * circle into a close button; Back or picking an action collapses it.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActionFabMenu(
    actions: List<FabAction>,
    icon: Symbol,
    contentDescription: String,
    modifier: Modifier = Modifier,
    expandedState: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null
) {
    var internalExpanded by rememberSaveable { mutableStateOf(false) }
    val expanded = expandedState ?: internalExpanded
    val setExpanded: (Boolean) -> Unit = { next ->
        internalExpanded = next
        onExpandedChange?.invoke(next)
    }
    BackHandler(expanded) { setExpanded(false) }
    FloatingActionButtonMenu(
        expanded = expanded,
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        button = {
            ToggleFloatingActionButton(
                checked = expanded,
                onCheckedChange = setExpanded,
                modifier = Modifier.semantics {
                    this.contentDescription = contentDescription
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }
            ) {
                SymbolIcon(
                    if (checkedProgress > 0.5f) OpenSplitIcons.Close else icon,
                    contentDescription = null,
                    modifier = Modifier.animateIcon({ checkedProgress })
                )
            }
        }
    ) {
        actions.forEach { action ->
            FloatingActionButtonMenuItem(
                onClick = { setExpanded(false); action.onClick() },
                icon = { SymbolIcon(action.icon, contentDescription = null) },
                text = { Text(action.label) }
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Preview
@Composable
private fun ConnectedChoiceGroupPreview() = OpenSplitTheme {
    ConnectedChoiceGroup(listOf("Month", "Year", "All time"), selectedIndex = 0, onSelect = {})
}
