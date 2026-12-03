@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.opensplit.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.opensplit.ui.theme.MoneyFontFamily
import com.opensplit.ui.theme.appIconButtonShapes
import com.opensplit.ui.theme.monoText
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * M3 Expressive cylindrical rotary drum dial paired with large tabular readout and accessible 48dp
 * step buttons (WCAG 2.5.7 gesture alternative). Drag or fling horizontally; on release the drum
 * carries momentum on the theme fast spatial spring and ticks a haptic on each step.
 */
@Composable
fun ExpressiveRotaryDial(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    modifier: Modifier = Modifier,
    step: Int = 1,
    majorEvery: Int = 5,
    height: Dp = 72.dp,
    stepRadians: Float = 0.09f,
    formatValue: (Int) -> String = { it.toString() },
    supportingText: String? = null,
) {
    val haptic = rememberHaptics()
    val reduced = rememberReducedMotion()
    val scope = rememberCoroutineScope()
    val position = remember { Animatable(value.toFloat()) }
    var dragPosition by remember { mutableFloatStateOf(value.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var lastEmitted by remember { mutableIntStateOf(value) }
    var widthPx by remember { mutableFloatStateOf(1f) }
    val snap = if (reduced) androidx.compose.animation.core.snap()
    else MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val settle = if (reduced) androidx.compose.animation.core.snap()
    else MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val currentOnChange by rememberUpdatedState(onValueChange)

    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val ridge = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = MaterialTheme.colorScheme.primary
    val lo = range.first.toFloat()
    val hi = range.last.toFloat()

    LaunchedEffect(value) {
        if (value != lastEmitted) {
            lastEmitted = value
            if (reduced) position.snapTo(value.toFloat()) else position.animateTo(value.toFloat(), settle)
        }
    }

    fun emit(v: Float) {
        val raw = v.roundToInt().coerceIn(range)
        val snapped = if (step > 1) {
            range.first + (((raw - range.first).toFloat() / step).roundToInt() * step)
        } else {
            raw
        }.coerceIn(range)
        if (snapped != lastEmitted) {
            lastEmitted = snapped
            haptic(ExpressiveHaptic.Tick)
            currentOnChange(snapped)
        }
    }

    fun stepBy(delta: Int) {
        val next = (value + delta).coerceIn(range)
        if (next != value) {
            scope.launch {
                if (reduced) position.snapTo(next.toFloat()) else position.animateTo(next.toFloat(), snap)
            }
            lastEmitted = next
            haptic(ExpressiveHaptic.Tick)
            currentOnChange(next)
        }
    }

    fun pxPerStep(): Float = ((widthPx / 2f - 8f) * stepRadians).coerceAtLeast(6f)
    val formatted = formatValue(value)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                supportingText?.let {
                    Text(
                        text = monoText { appendNumericTokens(it) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = formatted,
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MoneyFontFamily),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalIconButton(
                onClick = { stepBy(-step) },
                enabled = value > range.first,
                shapes = appIconButtonShapes(),
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Decrease $label" },
            ) {
                Text(
                    text = "\u2212",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = MoneyFontFamily),
                    fontWeight = FontWeight.Bold,
                )
            }

            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .clip(RoundedCornerShape(18.dp))
                    .background(track)
                    .focusable()
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft, Key.DirectionDown -> { stepBy(-step); true }
                            Key.DirectionRight, Key.DirectionUp -> { stepBy(step); true }
                            Key.PageDown -> { stepBy(-majorEvery); true }
                            Key.PageUp -> { stepBy(majorEvery); true }
                            Key.MoveHome -> { stepBy(range.first - value); true }
                            Key.MoveEnd -> { stepBy(range.last - value); true }
                            else -> false
                        }
                    }
                    .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .semantics {
                        contentDescription = label
                        stateDescription = formatted
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = value.toFloat(),
                            range = lo..hi,
                            steps = ((range.last - range.first) / step - 1).coerceAtLeast(0),
                        )
                        setProgress { target ->
                            val clamped = target.roundToInt().coerceIn(range)
                            scope.launch {
                                if (reduced) position.snapTo(clamped.toFloat())
                                else position.animateTo(clamped.toFloat(), snap)
                            }
                            emit(clamped.toFloat())
                            true
                        }
                    }
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { delta ->
                            dragPosition = (dragPosition - delta / pxPerStep()).coerceIn(lo, hi)
                            emit(dragPosition)
                        },
                        onDragStarted = {
                            scope.launch { position.stop() }
                            dragPosition = position.value
                            dragging = true
                        },
                        onDragStopped = { velocity ->
                            scope.launch { position.snapTo(dragPosition) }
                            dragging = false
                            val stepsPerSecond = -velocity / pxPerStep()
                            val momentum = if (reduced) 0f else stepsPerSecond * 0.12f
                            val target = (dragPosition + momentum).roundToInt().coerceIn(range)
                            scope.launch {
                                if (reduced) position.snapTo(target.toFloat())
                                else position.animateTo(target.toFloat(), snap, initialVelocity = stepsPerSecond)
                            }
                            emit(target.toFloat())
                        },
                    ),
            ) {
                val pos = if (dragging) dragPosition else position.value
                val radius = (size.width / 2f - 8.dp.toPx()).coerceAtLeast(8f)
                val centreX = size.width / 2f
                val visible = ceil((PI / 2) / stepRadians).toInt()
                val centre = pos.roundToInt()
                for (i in (centre - visible)..(centre + visible)) {
                    if (i < range.first || i > range.last) continue
                    val theta = (i - pos) * stepRadians
                    if (abs(theta) >= PI / 2) continue
                    val depth = cos(theta)
                    val major = i % majorEvery == 0
                    val near = abs(i - pos) < 0.5f
                    val w = (1f + depth * (if (major) 2.2f else 1.4f)).dp.toPx()
                    val h = size.height * (if (major) 0.46f else 0.30f)
                    drawRoundRect(
                        color = if (near) accent else ridge.copy(alpha = 0.18f + 0.7f * depth * depth),
                        topLeft = Offset(centreX + radius * sin(theta) - w / 2f, (size.height - h) / 2f),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(w / 2f),
                    )
                }
                drawCircle(
                    color = accent,
                    radius = 3.dp.toPx(),
                    center = Offset(centreX, size.height - 9.dp.toPx()),
                )
            }

            FilledTonalIconButton(
                onClick = { stepBy(step) },
                enabled = value < range.last,
                shapes = appIconButtonShapes(),
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Increase $label" },
            ) {
                Text(
                    text = "+",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = MoneyFontFamily),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
