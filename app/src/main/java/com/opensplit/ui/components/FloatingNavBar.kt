package com.opensplit.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opensplit.ui.theme.Symbol

/** One destination in [FloatingNavBar]. [badge] wraps the icon, e.g. an unread count. */
class FloatingNavItem(
    val label: String,
    val icon: Symbol,
    val selected: Boolean,
    val onClick: () -> Unit,
    val badge: (@Composable (@Composable () -> Unit) -> Unit)? = null
)

/**
 * Floating pill navigation bar: the selected destination expands into a filled pill with its
 * label, the rest are icon-only. An optional [action] (the screen's FAB) docks to the right.
 */
@Composable
fun FloatingNavBar(
    items: List<FloatingNavItem>,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                isTraversalGroup = true
                traversalIndex = -1f
            }
            // Localized subtle scrim at bottom so text never collides without washing out list content
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.65f to MaterialTheme.colorScheme.background.copy(alpha = 0.4f),
                    1f to MaterialTheme.colorScheme.background.copy(alpha = 0.92f)
                )
            )
            .navigationBarsPadding()
    ) {
        val isNarrow = maxWidth < 360.dp
        val hasAction = action != null
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isNarrow) 10.dp else 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 8.dp else 12.dp)
        ) {
            // Plain tonal pill like Pixel apps: no custom shadow or blur.
            Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f).heightIn(min = if (isNarrow) 64.dp else 72.dp)
            ) {
                Row(
                    modifier = Modifier
                        .height(IntrinsicSize.Min)
                        .padding(if (isNarrow) 6.dp else 8.dp)
                        .semantics {
                            collectionInfo = CollectionInfo(rowCount = 1, columnCount = items.size)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 2.dp else 4.dp)
                ) {
                    items.forEachIndexed { index, item ->
                        NavPill(
                            item = item,
                            index = index,
                            totalCount = items.size,
                            isNarrow = isNarrow,
                            hasAction = hasAction
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = hasAction,
                enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec())
            ) { action?.invoke() }
        }
    }
}

@Composable
private fun RowScope.NavPill(
    item: FloatingNavItem,
    index: Int,
    totalCount: Int,
    isNarrow: Boolean,
    hasAction: Boolean
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val container by animateColorAsState(
        targetValue = if (item.selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "navPill"
    )
    val content = if (item.selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    val selectedWeight = if (isNarrow && hasAction) 3.4f else 2.8f
    Surface(
        onClick = {
            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            item.onClick()
        },
        shape = androidx.compose.foundation.shape.CircleShape,
        color = container,
        contentColor = content,
        modifier = Modifier
            .weight(if (item.selected) selectedWeight else 1f)
            .fillMaxHeight()
            .semantics {
                role = Role.Tab
                selected = item.selected
                contentDescription = "${item.label}, ${index + 1} of $totalCount"
                collectionItemInfo = CollectionItemInfo(
                    rowIndex = 0,
                    rowSpan = 1,
                    columnIndex = index,
                    columnSpan = 1
                )
            }
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(
                horizontal = when {
                    !isNarrow -> 12.dp
                    item.selected -> 8.dp
                    else -> 0.dp
                }
            )
        ) {
            val icon: @Composable () -> Unit = {
                SymbolIcon(item.icon, contentDescription = null, tint = content, filled = item.selected)
            }
            Box { item.badge?.invoke(icon) ?: icon() }
            AnimatedVisibility(visible = item.selected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(if (isNarrow) 4.dp else 8.dp))
                    Text(
                        item.label,
                        style = if (isNarrow) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Bottom padding scrollable tab content needs so its last item can scroll clear of the bar. */
val FloatingNavBarClearance = 120.dp
