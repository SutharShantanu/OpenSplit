@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.opensplit.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import com.opensplit.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.opensplit.ui.theme.LocalReduceMotion
import com.opensplit.ui.theme.MoneyFontFamily
import com.opensplit.ui.theme.financialNegative
import com.opensplit.ui.theme.financialPositive
import com.opensplit.ui.viewmodel.CategorySpend
import com.opensplit.ui.viewmodel.DailySpendPoint
import com.opensplit.util.CurrencyFormatter
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.round
import kotlin.math.roundToInt

/** Short amount for compact chart axes and bar badges: 950, 4.2k, 51k, 1.3M. */
fun formatCompactChartAmount(v: Double): String {
    fun trim(x: Double) = if (x >= 10) "%.0f".format(x) else "%.1f".format(x).removeSuffix(".0")
    return when {
        v >= 1_000_000 -> trim(v / 1_000_000) + "M"
        v >= 1_000 -> trim(v / 1_000) + "k"
        else -> "%.0f".format(v)
    }
}

private fun Modifier.scrubSelection(
    count: Int,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    indexAt: (x: Float, width: Float) -> Int
): Modifier = this
    .pointerInput(count, selected) {
        detectTapGestures { pos ->
            if (count <= 0 || size.width <= 0) return@detectTapGestures
            val i = indexAt(pos.x, size.width.toFloat()).coerceIn(0, count - 1)
            onSelect(if (i == selected) null else i)
        }
    }
    .pointerInput(count) {
        detectHorizontalDragGestures(
            onDragStart = { pos ->
                if (count > 0 && size.width > 0) {
                    onSelect(indexAt(pos.x, size.width.toFloat()).coerceIn(0, count - 1))
                }
            },
            onHorizontalDrag = { change, _ ->
                if (count > 0 && size.width > 0) {
                    onSelect(indexAt(change.position.x, size.width.toFloat()).coerceIn(0, count - 1))
                }
            }
        )
    }

/** Floating M3 inverseSurface tooltip anchored over [anchorX] inside the chart bounds. */
@Composable
private fun AnalyticsChartTooltip(
    anchorX: Float,
    title: String,
    lines: List<Pair<String, Color?>>
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 3.dp,
        modifier = Modifier.layout { measurable, constraints ->
            val p = measurable.measure(constraints.copy(minWidth = 0))
            layout(constraints.maxWidth, p.height) {
                val x = (anchorX - p.width / 2f).toInt().coerceIn(0, (constraints.maxWidth - p.width).coerceAtLeast(0))
                p.place(x, 0)
            }
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
            lines.forEach { (text, dot) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (dot != null) {
                        Surface(shape = CircleShape, color = dot, modifier = Modifier.size(8.dp)) {}
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MoneyFontFamily)
                    )
                }
            }
        }
    }
}

/**
 * OpenFinance-inspired Canvas bar chart with horizontal gridlines, compact axis labels, floating
 * inverseSurface tooltip, horizontal drag scrubbing, and animated spatial bar reveal.
 */
@Composable
fun AnalyticsBarChart(
    values: List<Double>,
    labels: List<String>,
    currency: String,
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (values.isEmpty() || values.all { it <= 0.0 }) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(170.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.chart_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val c = MaterialTheme.colorScheme
    val maxVal = values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val currentIndex = selectedIndex.coerceIn(values.indices)
    val activeIndex by androidx.compose.runtime.rememberUpdatedState(currentIndex)
    val selectIndex by androidx.compose.runtime.rememberUpdatedState(onSelect)
    val selectedLabel = labels.getOrElse(currentIndex) { "" }
    val selectedValue = values.getOrElse(currentIndex) { 0.0 }
    val haptic = LocalHapticFeedback.current
    val reduced = LocalReduceMotion.current

    val reveal = remember(values) { androidx.compose.animation.core.Animatable(if (reduced) 1f else 0f) }
    val revealSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    androidx.compose.runtime.LaunchedEffect(reveal, reduced) {
        if (reduced) reveal.snapTo(1f) else reveal.animateTo(1f, revealSpec)
    }
    val k = if (reduced) 1f else reveal.value.coerceIn(0f, 1.08f)
    val textMeasurer = rememberTextMeasurer()
    val axisStyle = MaterialTheme.typography.labelSmall.copy(
        fontFamily = MoneyFontFamily,
        color = c.onSurfaceVariant
    )
    val peakIndex = values.indices.maxByOrNull { values[it] }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val plotWidth = maxOf(maxWidth, 48.dp * values.size)
        val scrollable = plotWidth > maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$selectedLabel · $currency${formatCompactChartAmount(selectedValue)}",
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MoneyFontFamily),
                    fontWeight = FontWeight.SemiBold,
                    color = c.onSurface
                )
                Text(
                    text = stringResource(if (scrollable) R.string.chart_scroll_bars else R.string.chart_bars),
                    style = MaterialTheme.typography.labelSmall,
                    color = c.onSurfaceVariant
                )
            }

            Column(Modifier.horizontalScroll(rememberScrollState()).width(plotWidth)) {
                var widthPx by remember { mutableFloatStateOf(0f) }
                if (widthPx > 0f) {
                    val slotW = widthPx / values.size
                    val prevVal = currentIndex.takeIf { it > 0 }?.let { values[it - 1] }
                    val lines = buildList {
                        add(stringResource(R.string.chart_spent, CurrencyFormatter.format(selectedValue, currency)) to c.primary)
                        if (prevVal != null && prevVal > 0.01) {
                            val deltaPct = ((selectedValue - prevVal) / prevVal * 100).roundToInt()
                            val arrow = if (deltaPct >= 0) "▲" else "▼"
                            val col = if (deltaPct >= 0) c.financialNegative else c.financialPositive
                            add(stringResource(R.string.chart_prior_pct, arrow, abs(deltaPct)) to col)
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        AnalyticsChartTooltip(
                            anchorX = currentIndex * slotW + slotW / 2f,
                            title = selectedLabel,
                            lines = lines
                        )
                    }
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .height(148.dp)
                            .onSizeChanged { widthPx = it.width.toFloat() }

                    ) {
                        val w = size.width
                        val h = size.height
                        val top = 14.dp.toPx()

                        // Gridlines at 0, 50% and 100% with compact axis labels cleanly clear of bars.
                        listOf(0f, 0.5f, 1f).forEach { f ->
                            val y = h - (h - top) * f
                            drawLine(
                                color = c.outlineVariant.copy(alpha = if (f == 0f) 1f else 0.4f),
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 1.dp.toPx()
                            )
                            if (f > 0f) {
                                drawText(
                                    textMeasurer = textMeasurer,
                                    text = "$currency${formatCompactChartAmount(maxVal * f)}",
                                    topLeft = Offset(0f, y - 14.dp.toPx()),
                                    style = axisStyle
                                )
                            }
                        }

                        val slotW = w / values.size.coerceAtLeast(1)
                        val barW = (slotW * 0.44f).coerceIn(8.dp.toPx(), 34.dp.toPx())
                        val radius = CornerRadius(barW / 2f, barW / 2f)
                        values.forEachIndexed { i, v ->
                            val centerX = i * slotW + slotW / 2f
                            val isSel = i == currentIndex
                            val isPeak = i == peakIndex
                            if (isSel) {
                                drawRoundRect(
                                    color = c.outlineVariant.copy(alpha = 0.28f),
                                    topLeft = Offset(i * slotW + 2.dp.toPx(), 0f),
                                    size = Size((slotW - 4.dp.toPx()).coerceAtLeast(1f), h),
                                    cornerRadius = CornerRadius(12.dp.toPx())
                                )
                            }
                            val bh = ((v.toFloat() / maxVal.toFloat()) * (h - top) * k)
                                .coerceAtLeast(if (v > 0.0) 4.dp.toPx() else 0f)
                            val baseColor = when {
                                isSel -> c.primary
                                isPeak -> c.tertiary
                                else -> c.primary.copy(alpha = 0.42f)
                            }
                            if (bh > 0f) {
                                drawRoundRect(
                                    color = baseColor,
                                    topLeft = Offset(centerX - barW / 2f, h - bh),
                                    size = Size(barW, bh),
                                    cornerRadius = radius
                                )
                            }
                        }
                    }

                    // Accessible clickable slots aligned with bars for tap & TalkBack / UI tests.
                    Row(
                        horizontalArrangement = Arrangement.Absolute.Left,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .height(148.dp)
                            .pointerInput(values.size, scrollable) {
                                if (scrollable) return@pointerInput
                                detectHorizontalDragGestures(
                                    onDragStart = { pos ->
                                        val idx = (pos.x / size.width.toFloat() * values.size).toInt().coerceIn(values.indices)
                                        if (idx != activeIndex) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectIndex(idx)
                                        }
                                    },
                                    onHorizontalDrag = { change, _ ->
                                        val idx = (change.position.x / size.width.toFloat() * values.size).toInt().coerceIn(values.indices)
                                        if (idx != activeIndex) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            selectIndex(idx)
                                        }
                                    }
                                )
                            }
                    ) {
                        values.forEachIndexed { i, v ->
                            val label = labels.getOrElse(i) { stringResource(R.string.chart_period, i + 1) }
                            val isSel = i == currentIndex
                            val spokenValue = stringResource(R.string.chart_value, label, "$currency${formatCompactChartAmount(v)}")
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = stringResource(R.string.chart_show, label)
                                    ) {
                                        if (i != currentIndex) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelect(i)
                                    }
                                    .semantics {
                                        contentDescription = spokenValue
                                        selected = isSel
                                    }
                            )
                        }
                    }
                }

                // Keep labels aligned with the chronological Canvas axis in RTL.
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Absolute.Left) {
                    val dense = values.size > 8
                    values.forEachIndexed { i, _ ->
                        val label = labels.getOrElse(i) { "" }
                        val showText = !dense || i % 2 == 0 || i == values.lastIndex || i == currentIndex
                        Text(
                            text = if (showText) label else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (i == currentIndex) c.primary else c.onSurfaceVariant,
                            fontWeight = if (i == currentIndex) FontWeight.Bold else null,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Clip,
                            modifier = Modifier
                                .weight(1f)
                                .clearAndSetSemantics {}
                        )
                    }
                }
            }
        }
    }
}

/**
 * OpenFinance-style smooth cubic-Bezier trend line chart with vertical gradient fill, dashed cursor
 * guide, floating inverseSurface tooltip, and drag-to-scrub selection.
 */
@Composable
fun SpendTrendLineChart(
    values: List<Double>,
    labels: List<String>,
    currency: String,
    selectedIndex: Int = 0,
    onSelect: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (values.size < 2 || values.all { it <= 0.0 }) {
        AnalyticsBarChart(
            values = values,
            labels = labels,
            currency = currency,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier
        )
        return
    }

    val c = MaterialTheme.colorScheme
    val lineColor = c.primary
    val fillColor = c.primaryContainer.copy(alpha = 0.52f)
    val dotCenter = c.surfaceContainer
    val currentIndex = selectedIndex.coerceIn(values.indices)
    val activeIndex by androidx.compose.runtime.rememberUpdatedState(currentIndex)
    val selectIndex by androidx.compose.runtime.rememberUpdatedState(onSelect)
    val selectedLabel = labels.getOrElse(currentIndex) { "" }
    val selectedValue = values.getOrElse(currentIndex) { 0.0 }
    val haptic = LocalHapticFeedback.current
    val last = (values.size - 1).coerceAtLeast(1)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$selectedLabel · $currency${formatCompactChartAmount(selectedValue)}",
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = MoneyFontFamily),
                fontWeight = FontWeight.SemiBold,
                color = c.onSurface
            )
            Text(
                text = stringResource(R.string.chart_points),
                style = MaterialTheme.typography.labelSmall,
                color = c.onSurfaceVariant
            )
        }

        var widthPx by remember { mutableFloatStateOf(0f) }
        val density = LocalDensity.current
        if (widthPx > 0f) {
            val padX = with(density) { 8.dp.toPx() }
            val prevVal = currentIndex.takeIf { it > 0 }?.let { values[it - 1] }
            val lines = buildList {
                add(stringResource(R.string.chart_spent, CurrencyFormatter.format(selectedValue, currency)) to lineColor)
                if (prevVal != null && prevVal > 0.01) {
                    val diff = selectedValue - prevVal
                    val arrow = if (diff >= 0) "▲" else "▼"
                    val col = if (diff >= 0) c.financialNegative else c.financialPositive
                    add(stringResource(R.string.chart_prior, arrow, "$currency${formatCompactChartAmount(abs(diff))}") to col)
                }
            }
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                AnalyticsChartTooltip(
                    anchorX = padX + (currentIndex.toFloat() / last) * (widthPx - padX * 2),
                    title = selectedLabel,
                    lines = lines
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(146.dp)
                    .semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(currentIndex.toFloat(), 0f..last.toFloat(), (last - 1).coerceAtLeast(0))
                        stateDescription = "$selectedLabel, $currency${formatCompactChartAmount(selectedValue)}"
                        setProgress { selectIndex(it.roundToInt().coerceIn(values.indices)); true }
                    }
                    .onSizeChanged { widthPx = it.width.toFloat() }
                    .pointerInput(values.size, currentIndex) {
                        detectTapGestures { pos ->
                            val idx = round(pos.x / size.width.toFloat() * last).toInt().coerceIn(values.indices)
                            if (idx != currentIndex) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(idx)
                        }
                    }
                    .pointerInput(values.size) {
                        detectHorizontalDragGestures(
                            onDragStart = { pos ->
                                val idx = round(pos.x / size.width.toFloat() * last).toInt().coerceIn(values.indices)
                                if (idx != activeIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectIndex(idx)
                                }
                            },
                            onHorizontalDrag = { change, _ ->
                                val idx = round(change.position.x / size.width.toFloat() * last).toInt().coerceIn(values.indices)
                                if (idx != activeIndex) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectIndex(idx)
                                }
                            }
                        )
                    }
            ) {
                val minV = 0.0
                val maxV = values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
                val range = (maxV - minV).coerceAtLeast(1.0).toFloat()
                val w = size.width
                val h = size.height
                val padY = 16.dp.toPx()
                val padX = 8.dp.toPx()

                drawLine(c.outlineVariant.copy(alpha = 0.45f), Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1.dp.toPx())
                drawLine(c.outlineVariant, Offset(0f, h - 1.dp.toPx()), Offset(w, h - 1.dp.toPx()), strokeWidth = 1.dp.toPx())

                val coords = values.mapIndexed { idx, pt ->
                    val x = padX + (idx.toFloat() / last) * (w - padX * 2)
                    val y = (h - padY) - ((pt - minV).toFloat() / range) * (h - padY * 2)
                    Offset(x, y)
                }

                val linePath = Path().apply {
                    moveTo(coords.first().x, coords.first().y)
                    for (i in 1 until coords.size) {
                        val prev = coords[i - 1]
                        val curr = coords[i]
                        val midX = (prev.x + curr.x) / 2f
                        cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(coords.last().x, h)
                    lineTo(coords.first().x, h)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(listOf(fillColor, Color.Transparent))
                )
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )

                val selCoord = coords[currentIndex]
                drawLine(
                    color = lineColor.copy(alpha = 0.5f),
                    start = Offset(selCoord.x, 0f),
                    end = Offset(selCoord.x, h),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                )

                coords.forEachIndexed { i, pt ->
                    val big = i == currentIndex
                    drawCircle(color = lineColor, radius = (if (big) 7f else 4.5f).dp.toPx(), center = pt)
                    drawCircle(color = dotCenter, radius = (if (big) 3f else 2f).dp.toPx(), center = pt)
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val step = if (values.size > 7) 2 else 1
            values.indices.filter { it % step == 0 || it == values.lastIndex }.forEach { i ->
                Text(
                    text = labels.getOrElse(i) { "" },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == currentIndex) c.primary else c.onSurfaceVariant,
                    fontWeight = if (i == currentIndex) FontWeight.Bold else null,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * OpenFinance-style daily spend pulse chart with dashed average line, peak highlight in
 * `tertiary`, and interactive tap/scrub tooltip comparing any day against the active-day average.
 */
@Composable
fun DailySpendPulseChart(
    series: List<DailySpendPoint>,
    currency: String,
    modifier: Modifier = Modifier
) {
    if (series.isEmpty()) return
    val c = MaterialTheme.colorScheme
    val maxDay = series.maxOfOrNull { it.amount }?.coerceAtLeast(1.0) ?: 1.0
    val peak = series.maxByOrNull { it.amount }
    val spendDays = series.filter { it.amount > 0.01 }
    val average = if (spendDays.isEmpty()) 0.0 else spendDays.sumOf { it.amount } / spendDays.size

    var selected by remember(series.size) { mutableStateOf<Int?>(null) }
    val haptic = LocalHapticFeedback.current
    val onSelect: (Int?) -> Unit = { idx ->
        if (idx != selected) {
            if (idx != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            selected = idx
        }
    }

    val desc = if (spendDays.isEmpty()) {
        stringResource(R.string.chart_daily_empty)
    } else {
        stringResource(R.string.chart_daily_desc, series.size, "$currency${formatCompactChartAmount(peak?.amount ?: 0.0)}", peak?.label.orEmpty())
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = desc
                if (series.isNotEmpty()) {
                    val index = selected ?: 0
                    progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..series.lastIndex.toFloat(), (series.size - 2).coerceAtLeast(0))
                    stateDescription = "${series[index].label}, $currency${formatCompactChartAmount(series[index].amount)}"
                    setProgress { onSelect(it.roundToInt().coerceIn(series.indices)); true }
                }
            }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.chart_daily),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = c.onSurface
            )
            Text(
                text = stringResource(R.string.chart_stats, "$currency${formatCompactChartAmount(peak?.amount ?: 0.0)}", "$currency${formatCompactChartAmount(average)}"),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MoneyFontFamily),
                color = c.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))

        var widthPx by remember { mutableFloatStateOf(0f) }
        val sel = selected?.let { series.getOrNull(it) }
        if (sel != null && widthPx > 0f) {
            val slotW = widthPx / series.size
            val lines = buildList {
                add((if (sel.amount <= 0.01) stringResource(R.string.chart_none) else stringResource(R.string.chart_spent, CurrencyFormatter.format(sel.amount, currency))) to c.primary)
                if (average > 0.01 && sel.amount > 0.01) {
                    val note = if (sel.amount >= average) {
                        stringResource(R.string.chart_above, "$currency${formatCompactChartAmount(sel.amount - average)}")
                    } else {
                        stringResource(R.string.chart_below, "$currency${formatCompactChartAmount(average - sel.amount)}")
                    }
                    add(note to null)
                }
            }
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                AnalyticsChartTooltip(
                    anchorX = selected!! * slotW + slotW / 2f,
                    title = sel.label,
                    lines = lines
                )
            }
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(106.dp)
                    .onSizeChanged { widthPx = it.width.toFloat() }
                    .scrubSelection(series.size, selected, onSelect) { x, w -> (x / w * series.size).toInt() }
            ) {
                val w = size.width
                val h = size.height
                val top = 10.dp.toPx()
                drawLine(c.outlineVariant, Offset(0f, h - 1.dp.toPx()), Offset(w, h - 1.dp.toPx()), strokeWidth = 1.dp.toPx())

                if (average > 0.01) {
                    val y = h - (average.toFloat() / maxDay.toFloat()) * (h - top)
                    drawLine(
                        color = c.onSurfaceVariant.copy(alpha = 0.6f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                    )
                }

                val slotW = w / series.size.coerceAtLeast(1)
                val barW = (slotW * 0.62f).coerceIn(3.dp.toPx(), 24.dp.toPx())
                val radius = CornerRadius(barW / 2f, barW / 2f)
                series.forEachIndexed { idx, pt ->
                    val bh = ((pt.amount.toFloat() / maxDay.toFloat()) * (h - top))
                        .coerceAtLeast(if (pt.amount > 0.01) 3.dp.toPx() else 0f)
                    val dim = if (selected != null && selected != idx) 0.35f else 1f
                    val color = if (peak != null && peak.dayNumber == pt.dayNumber && pt.amount > 0.01) {
                        c.tertiary
                    } else {
                        c.primary
                    }
                    if (bh > 0f) {
                        drawRoundRect(
                            color = color.copy(alpha = dim),
                            topLeft = Offset(idx * slotW + (slotW - barW) / 2f, h - bh),
                            size = Size(barW, bh),
                            cornerRadius = radius
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (series.size <= 7) {
                series.forEachIndexed { idx, pt ->
                    Text(
                        text = pt.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected == idx) c.primary else c.onSurfaceVariant,
                        fontWeight = if (selected == idx) FontWeight.Bold else null,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                listOfNotNull(
                    series.firstOrNull()?.dayNumber,
                    series.getOrNull(series.size / 2)?.dayNumber,
                    series.lastOrNull()?.dayNumber
                ).forEach { dayNum ->
                    Text(
                        text = "$dayNum",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MoneyFontFamily),
                        color = c.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Interactive OpenFinance-style category donut ring with StrokeCap.Round, 4° gaps, tap-to-enlarge
 * slices, tap-center-to-clear, and dynamic center category readout.
 */
@Composable
fun InteractiveCategoryDonutChart(
    categories: List<CategorySpend>,
    currency: String,
    selectedCategory: String?,
    onSelectCategory: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val emptyRingColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val total = categories.sumOf { it.amount }.coerceAtLeast(0.0)
    val selectedIndex = categories.indexOfFirst { it.category == selectedCategory }.takeIf { it >= 0 }
    val haptic = LocalHapticFeedback.current

    val chartDesc = if (categories.isEmpty()) {
        stringResource(R.string.chart_category_empty)
    } else {
        val top = categories.take(3).map {
            stringResource(R.string.chart_category_share, it.category, (it.percentage * 100).roundToInt())
        }.joinToString(", ")
        stringResource(R.string.chart_categories, top)
    }

    Box(
        modifier = modifier
            .size(196.dp)
            .semantics { contentDescription = chartDesc }
            .pointerInput(categories, selectedCategory) {
                detectTapGestures { pos ->
                    if (categories.isEmpty() || total <= 0.0) return@detectTapGestures
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = (pos - c).getDistance()
                    if (r < size.width * 0.28f) {
                        if (selectedCategory != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectCategory(null)
                        return@detectTapGestures
                    }
                    var deg = Math.toDegrees(atan2((pos.y - c.y).toDouble(), (pos.x - c.x).toDouble())).toFloat() + 90f
                    if (deg < 0f) deg += 360f
                    var acc = 0f
                    val hitIdx = categories.indexOfFirst {
                        acc += ((it.amount / total).toFloat()) * 360f
                        deg <= acc
                    }
                    val hitCat = categories.getOrNull(hitIdx)?.category
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectCategory(hitCat)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(196.dp)) {
            val strokePx = 22.dp.toPx()
            val inset = strokePx / 2f + 6.dp.toPx()
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            if (categories.isEmpty() || total <= 0.0) {
                drawArc(
                    color = emptyRingColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            } else {
                var startAngle = -90f
                val gapDeg = if (categories.size > 1) 4f else 0f
                categories.forEachIndexed { i, cat ->
                    val rawSweep = ((cat.amount / total).toFloat()) * 360f
                    val sweep = (rawSweep - gapDeg).coerceAtLeast(3f)
                    val isSel = selectedIndex == i
                    val (_, sliceColor) = categoryColors(cat.category, isDark)
                    drawArc(
                        color = sliceColor.copy(alpha = if (selectedIndex == null || isSel) 1f else 0.30f),
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = if (isSel) strokePx * 1.32f else strokePx, cap = StrokeCap.Round)
                    )
                    startAngle += rawSweep
                }
            }
        }

        val sel = selectedIndex?.let { categories.getOrNull(it) }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(120.dp)
        ) {
            Text(
                text = sel?.category?.uppercase() ?: stringResource(R.string.chart_total),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "$currency${formatCompactChartAmount(sel?.amount ?: total)}",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MoneyFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            if (sel != null) {
                Text(
                    text = stringResource(R.string.chart_share, (sel.percentage * 100).roundToInt()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
