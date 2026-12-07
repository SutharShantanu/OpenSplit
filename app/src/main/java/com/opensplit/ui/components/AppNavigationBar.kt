package com.opensplit.ui.components

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarArrangement
import androidx.compose.material3.ShortNavigationBarDefaults
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opensplit.ui.theme.Symbol

/** One destination in [AppNavigationBar]. [badge] wraps the icon, e.g. an unread count. */
class AppNavigationItem(
    val label: String,
    val icon: Symbol,
    val selected: Boolean,
    val onClick: () -> Unit,
    val badge: (@Composable (@Composable () -> Unit) -> Unit)? = null
)

/**
 * Bottom navigation styled like OpenFinance's M3 Expressive [ShortNavigationBar]: an opaque
 * surface-container bar with equal-weight, icon-over-label destinations.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppNavigationBar(
    items: List<AppNavigationItem>,
    modifier: Modifier = Modifier
) {
    ShortNavigationBar(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        arrangement = ShortNavigationBarArrangement.EqualWeight,
        windowInsets = ShortNavigationBarDefaults.windowInsets
    ) {
        items.forEachIndexed { index, item ->
            val icon: @Composable () -> Unit = {
                SymbolIcon(item.icon, contentDescription = null, filled = item.selected)
            }
            ShortNavigationBarItem(
                selected = item.selected,
                onClick = item.onClick,
                modifier = Modifier.semantics {
                    contentDescription = "${item.label}, ${index + 1} of ${items.size}"
                },
                iconPosition = NavigationItemIconPosition.Top,
                icon = { item.badge?.invoke(icon) ?: icon() },
                label = {
                    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                    val compactLabelStyle = if (fontScale >= 1.3f) {
                        MaterialTheme.typography.labelSmall.copy(
                            fontSize = (MaterialTheme.typography.labelSmall.fontSize.value * 0.88f).sp,
                            lineHeight = (MaterialTheme.typography.labelSmall.lineHeight.value * 0.9f).sp
                        )
                    } else {
                        MaterialTheme.typography.labelMedium
                    }
                    Text(
                        text = item.label,
                        style = compactLabelStyle,
                        maxLines = 2,
                        softWrap = true,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

/** Bottom padding scrollable tab content needs so its last item can scroll clear of the bar. */
val AppNavigationBarClearance = 120.dp
