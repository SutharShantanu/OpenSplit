@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.opensplit.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opensplit.ui.theme.MoneyFontFamily
import com.opensplit.ui.theme.OpenSplitIcons
import com.opensplit.ui.theme.OpenSplitTokens
import com.opensplit.ui.theme.Symbol
import com.opensplit.ui.theme.appIconButtonShapes
import com.opensplit.ui.theme.financialPositive
import com.opensplit.ui.theme.financialPositiveContainer
import com.opensplit.ui.theme.monoText
import kotlin.math.roundToInt

/** Visual emphasis tone for badges and summary lines. */
enum class ExpressiveTone {
    Neutral,
    Primary,
    Secondary,
    Tertiary,
    Positive,
    Error,
}

@Composable
private fun toneColors(tone: ExpressiveTone): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (tone) {
        ExpressiveTone.Neutral -> c.surfaceContainerHigh to c.onSurfaceVariant
        ExpressiveTone.Primary -> c.primaryContainer to c.onPrimaryContainer
        ExpressiveTone.Secondary -> c.secondaryContainer to c.onSecondaryContainer
        ExpressiveTone.Tertiary -> c.tertiaryContainer to c.onTertiaryContainer
        ExpressiveTone.Positive -> c.financialPositiveContainer to c.financialPositive
        ExpressiveTone.Error -> c.errorContainer to c.onErrorContainer
    }
}

/**
 * M3 Expressive status badge / tag: uppercase or short status fragment with optional leading [icon]
 * or subtle breathing [liveDot], keeping prose in Google Sans Flex and any numeric tokens in
 * [MoneyFontFamily].
 */
@Composable
fun StatusBadge(
    label: String,
    modifier: Modifier = Modifier,
    tone: ExpressiveTone = ExpressiveTone.Primary,
    icon: Symbol? = null,
    liveDot: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val (defaultBg, defaultFg) = toneColors(tone)
    val bg = containerColor ?: defaultBg
    val fg = contentColor ?: defaultFg
    val breath = if (liveDot) rememberBreathing() else 0f
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (liveDot) {
                Surface(
                    shape = CircleShape,
                    color = fg.copy(alpha = 0.65f + 0.35f * breath),
                    modifier = Modifier.size(6.dp),
                ) {}
            } else if (icon != null) {
                SymbolIcon(
                    symbol = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(12.dp),
                )
            }
            Text(
                text = monoText { appendNumericTokens(label) },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 2,
                softWrap = true,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Direction for [ExpressiveValuePill]. Color is always paired with an arrow icon. */
enum class ValueDirection { Up, Down }

/**
 * Value pill showing a signed metric change (percentage or currency delta) paired with a mandatory
 * directional arrow icon so meaning never relies on colour alone.
 */
@Composable
fun ExpressiveValuePill(
    valueText: String,
    direction: ValueDirection,
    modifier: Modifier = Modifier,
    suffix: String = "",
    containerColor: Color? = null,
    contentColor: Color? = null,
    accessibilityLabel: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val defaultBg = if (direction == ValueDirection.Down) {
        scheme.financialPositiveContainer
    } else {
        scheme.errorContainer.copy(alpha = 0.72f)
    }
    val defaultFg = if (direction == ValueDirection.Down) {
        scheme.financialPositive
    } else {
        scheme.onErrorContainer
    }
    val bg = containerColor ?: defaultBg
    val fg = contentColor ?: defaultFg
    val arrow = if (direction == ValueDirection.Up) OpenSplitIcons.ArrowUpward else OpenSplitIcons.ArrowDownward
    val spoken = accessibilityLabel ?: buildString {
        append(if (direction == ValueDirection.Up) "Up " else "Down ")
        append(valueText)
        if (suffix.isNotBlank()) append(" $suffix")
    }

    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = spoken
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            SymbolIcon(
                symbol = arrow,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = monoText {
                    appendMono(valueText)
                    if (suffix.isNotBlank()) append(" $suffix")
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = fg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * M3 Expressive metric tile: displays a single formatted numeric [value] in tabular [MoneyFontFamily]
 * beside a short [label]. At most one tile in a group should set [highlighted] = `true`.
 */
@Composable
fun ExpressiveStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: Symbol? = null,
    supporting: String? = null,
    highlighted: Boolean = false,
    tone: ExpressiveTone = if (highlighted) ExpressiveTone.Primary else ExpressiveTone.Neutral,
    containerColor: Color? = null,
    valueColor: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = containerColor ?: when {
        highlighted -> scheme.primaryContainer
        tone != ExpressiveTone.Neutral -> toneColors(tone).first
        else -> scheme.surfaceContainer
    }
    val fg = when {
        highlighted -> scheme.onPrimaryContainer
        tone != ExpressiveTone.Neutral -> toneColors(tone).second
        else -> scheme.onSurface
    }
    val labelFg = if (highlighted) scheme.onPrimaryContainer.copy(alpha = 0.85f) else scheme.onSurfaceVariant

    Surface(
        shape = MaterialTheme.shapes.large,
        color = bg,
        tonalElevation = 0.dp,
        modifier = modifier.semantics(mergeDescendants = true) {},
    ) {
        Column(
            modifier = Modifier.padding(OpenSplitTokens.SpaceMD),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (icon != null) {
                    SymbolIcon(
                        symbol = icon,
                        contentDescription = null,
                        tint = if (highlighted) fg else scheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = labelFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = monoText { appendNumericTokens(value) },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = valueColor ?: fg,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            supporting?.let {
                Text(
                    text = monoText { appendNumericTokens(it) },
                    style = MaterialTheme.typography.bodySmall,
                    color = labelFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One entry in an [ExpressiveSummaryList]. */
data class SummaryLineItem(
    val label: AnnotatedString,
    val value: String,
    val tone: ExpressiveTone = ExpressiveTone.Neutral,
    val isTotal: Boolean = false,
) {
    constructor(
        label: String,
        value: String,
        tone: ExpressiveTone = ExpressiveTone.Neutral,
        isTotal: Boolean = false,
    ) : this(AnnotatedString(label), value, tone, isTotal)
}

/**
 * Receipt-style key/value summary list with right-aligned tabular numerals and optional total row.
 */
@Composable
fun ExpressiveSummaryList(
    rows: List<SummaryLineItem>,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    footnote: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(OpenSplitTokens.SpaceMD),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rows.forEachIndexed { index, row ->
                val isFree = row.value.equals("Free", ignoreCase = true)
                val valueColor = when {
                    isFree || row.tone == ExpressiveTone.Positive -> scheme.financialPositive
                    row.tone == ExpressiveTone.Error -> scheme.error
                    row.isTotal -> scheme.primary
                    else -> scheme.onSurface
                }
                val labelColor = if (row.isTotal) scheme.onSurface else scheme.onSurfaceVariant

                if (row.isTotal && index > 0) {
                    Spacer(Modifier.height(2.dp))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {},
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = row.label,
                        style = if (row.isTotal) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                        fontWeight = if (row.isTotal) FontWeight.Bold else FontWeight.Normal,
                        color = labelColor,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                    )
                    Text(
                        text = if (isFree) AnnotatedString("Free") else monoText { appendNumericTokens(row.value) },
                        style = if (row.isTotal) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = valueColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            footnote?.let {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = monoText { appendNumericTokens(it) },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * M3 Expressive tonal card (`surfaceContainerLow`, 0dp elevation, `extraLarge` corners at rest)
 * that morphs corner radius inward while pressed when [onClick] is supplied.
 */
@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (pressed && onClick != null && !reduced) 14.dp else 28.dp,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "cardCornerMorph",
    )
    val cardShape = RoundedCornerShape(corner)
    val clickModifier = if (onClick != null) {
        Modifier
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick,
            )
    } else {
        Modifier
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(clickModifier),
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        content = content,
    )
}

/**
 * Vertical list wrapper using M3 Expressive 2dp tonal gaps and position-aware [segmentShape]
 * corners instead of hairline dividers.
 */
@Composable
fun <T> ExpressiveGroupedList(
    items: List<T>,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    onItemClick: ((Int, T) -> Unit)? = null,
    itemContent: @Composable (index: Int, item: T) -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEachIndexed { index, item ->
            val itemModifier = if (onItemClick != null) {
                Modifier.clickable { onItemClick(index, item) }
            } else {
                Modifier
            }
            ExpressiveGroupedListItem(
                index = index,
                count = items.size,
                modifier = itemModifier,
                containerColor = containerColor,
            ) {
                itemContent(index, item)
            }
        }
    }
}

@Composable
fun ExpressiveGroupedListItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    content: @Composable () -> Unit,
) {
    val shape = segmentShape(index, count)
    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .clip(shape),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

/**
 * Labeled M3 Expressive [Slider] displaying a large tabular [MoneyFontFamily] readout above and
 * accessible 48dp step buttons for motor/keyboard accessibility alongside drag scrubbing.
 */
@Composable
fun ExpressiveSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    stepAmount: Float = ((valueRange.endInclusive - valueRange.start) / 20f).coerceAtLeast(1f),
    steps: Int = 0,
    formatValue: (Float) -> String = { it.roundToInt().toString() },
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val haptic = rememberHaptics()
    var lastBucket by remember { mutableIntStateOf(((value - valueRange.start) / stepAmount).roundToInt()) }
    val formatted = formatValue(value)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatted,
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MoneyFontFamily),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilledTonalIconButton(
                onClick = {
                    val next = (value - stepAmount).coerceIn(valueRange)
                    haptic(ExpressiveHaptic.Tick)
                    onValueChange(next)
                    onValueChangeFinished?.invoke()
                },
                enabled = value > valueRange.start,
                shapes = appIconButtonShapes(),
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Decrease $label" },
            ) {
                Text(
                    text = "\u2212",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MoneyFontFamily),
                    fontWeight = FontWeight.Bold,
                )
            }
            val clampedValue = value.coerceIn(valueRange)
            val sliderState = remember(steps, valueRange) {
                SliderState(
                    value = clampedValue,
                    steps = steps,
                    trackRange = valueRange,
                )
            }
            sliderState.value = clampedValue
            Slider(
                state = sliderState,
                onValueChange = { next ->
                    val bucket = ((next - valueRange.start) / stepAmount).roundToInt()
                    if (bucket != lastBucket) {
                        lastBucket = bucket
                        haptic(ExpressiveHaptic.Tick)
                    }
                    onValueChange(next)
                },
                onValueChangeFinished = onValueChangeFinished,
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ),
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        contentDescription = label
                        stateDescription = formatted
                    },
            )
            FilledTonalIconButton(
                onClick = {
                    val next = (value + stepAmount).coerceIn(valueRange)
                    haptic(ExpressiveHaptic.Tick)
                    onValueChange(next)
                    onValueChangeFinished?.invoke()
                },
                enabled = value < valueRange.endInclusive,
                shapes = appIconButtonShapes(),
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Increase $label" },
            ) {
                Text(
                    text = "+",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = MoneyFontFamily),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * Shared header row for modal bottom sheets: shaped leading emblem, optional eyebrow badge, title,
 * subtitle, and accessible 48dp dismiss button.
 */
@Composable
fun ExpressiveBottomSheetHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    eyebrow: String? = null,
    icon: Symbol? = null,
    onDismiss: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (icon != null) {
            ShapeAvatar(
                size = 44.dp,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                SymbolIcon(
                    symbol = icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            eyebrow?.let {
                StatusBadge(label = it, tone = ExpressiveTone.Secondary)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            subtitle?.let {
                Text(
                    text = monoText { appendNumericTokens(it) },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        onDismiss?.let { dismiss ->
            IconButton(
                onClick = dismiss,
                shapes = appIconButtonShapes(),
                modifier = Modifier.size(48.dp),
            ) {
                SymbolIcon(OpenSplitIcons.Close, contentDescription = "Close")
            }
        }
    }
}
