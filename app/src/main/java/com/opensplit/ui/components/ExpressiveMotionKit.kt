@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.opensplit.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.PredictiveBackHandler
import com.opensplit.ui.theme.LocalReduceMotion
import com.opensplit.ui.theme.MoneyFontFamily
import kotlinx.coroutines.CancellationException

/**
 * Returns whether reduced motion is requested either by OpenSplit's in-app accessibility
 * preference ([LocalReduceMotion]) or the Android system animator duration scale (`0`).
 */
@Composable
fun rememberReducedMotion(): Boolean = LocalReduceMotion.current

/** Semantic haptic moments aligned with M3 Expressive Kit. */
enum class ExpressiveHaptic {
    Confirm,
    Tick,
    Toggle,
    DragRelease,
    Error,
}

/** Returns a stable dispatcher mapping [ExpressiveHaptic] onto platform [HapticFeedbackType]. */
@Composable
fun rememberHaptics(enabled: Boolean = true): (ExpressiveHaptic) -> Unit {
    val feedback = LocalHapticFeedback.current
    return remember(feedback, enabled) {
        { kind ->
            if (enabled) {
                val type = when (kind) {
                    ExpressiveHaptic.Confirm -> HapticFeedbackType.Confirm
                    ExpressiveHaptic.Tick -> HapticFeedbackType.SegmentFrequentTick
                    ExpressiveHaptic.Toggle -> HapticFeedbackType.ToggleOn
                    ExpressiveHaptic.DragRelease -> HapticFeedbackType.GestureThresholdActivate
                    ExpressiveHaptic.Error -> HapticFeedbackType.Reject
                }
                feedback.performHapticFeedback(type)
            }
        }
    }
}

/**
 * Scales briefly toward [peakScale] and settles with the theme fast spatial spring whenever [key]
 * changes. Skips the initial composition and honors [rememberReducedMotion].
 */
@Composable
fun Modifier.statePulse(key: Any?, peakScale: Float = 1.04f): Modifier {
    val scale = remember { Animatable(1f) }
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val reduced = rememberReducedMotion()
    val isFirst = remember { booleanArrayOf(true) }
    LaunchedEffect(key) {
        if (isFirst[0]) {
            isFirst[0] = false
            return@LaunchedEffect
        }
        if (reduced) return@LaunchedEffect
        scale.snapTo(peakScale)
        scale.animateTo(1f, spring)
    }
    return graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

/** Directional one-shot micro-animation for action icons. */
enum class IconMotion { Wiggle, Flip, Spin }

/** Plays [motion] once each time [trigger] becomes a new non-zero integer. */
@Composable
fun Modifier.iconMotion(trigger: Int, motion: IconMotion): Modifier {
    val rotation = remember { Animatable(0f) }
    val fast = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val default = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val reduced = rememberReducedMotion()
    LaunchedEffect(trigger) {
        if (trigger == 0 || reduced) return@LaunchedEffect
        rotation.snapTo(0f)
        when (motion) {
            IconMotion.Wiggle -> for (angle in listOf(-6f, 6f, -3f, 0f)) {
                rotation.animateTo(angle, tween(durationMillis = 70, easing = LinearEasing))
            }
            IconMotion.Flip -> rotation.animateTo(180f, fast)
            IconMotion.Spin -> rotation.animateTo(360f, default)
        }
        rotation.snapTo(0f)
    }
    return graphicsLayer { rotationZ = rotation.value }
}

private class RollDirection(var last: String, var dir: Int)

/**
 * M3 Expressive per-character rolling counter. Only changed characters roll vertically, right to
 * left [staggerMillis] apart, in tabular [MoneyFontFamily]. Exposes one unified [contentDescription]
 * so TalkBack never reads individual digit glyphs separately, and falls back to cross-fade/snap when
 * reduced motion is enabled.
 */
@Composable
fun DigitRoll(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    contentDescription: String = text,
    staggerMillis: Int = 30,
) {
    val holder = remember { RollDirection(text, 1) }
    val dir = remember(text) {
        val prev = holder.last.filter(Char::isDigit).toLongOrNull()
        val next = text.filter(Char::isDigit).toLongOrNull()
        holder.dir = if (prev == null || next == null || next >= prev) 1 else -1
        holder.last = text
        holder.dir
    }
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val reduced = rememberReducedMotion()
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier.clearAndSetSemantics { this.contentDescription = contentDescription }) {
        val baseSp = if (style.fontSize.isSp) style.fontSize.value else 32f
        val maxFitSp = if (maxWidth.value.isFinite() && text.isNotEmpty()) {
            ((maxWidth.value * 0.94f) / (text.length * 0.65f * fontScale.coerceAtLeast(1f))).coerceAtLeast(14f)
        } else {
            baseSp
        }
        val fittedSize = minOf(baseSp, maxFitSp).sp
        val effectiveStyle = remember(style, color, fittedSize) {
            val withMono = style.copy(fontFamily = MoneyFontFamily, fontSize = fittedSize)
            if (color != Color.Unspecified) withMono.copy(color = color) else withMono
        }

        Row {
            text.forEachIndexed { index, char ->
                val fromRight = text.length - 1 - index
                key(fromRight) {
                    AnimatedContent(
                        targetState = char,
                        transitionSpec = {
                            val delay = fromRight * staggerMillis
                            val transform = if (reduced) {
                                fadeIn(effects) togetherWith fadeOut(effects)
                            } else {
                                (slideInVertically(spatial) { h -> h * dir } + fadeIn(tween(90, delay))) togetherWith
                                    (slideOutVertically(tween(180, delay, FastOutSlowInEasing)) { h -> -h * dir } +
                                        fadeOut(tween(120, delay)))
                            }
                            transform using SizeTransform(clip = true)
                        },
                        label = "digitRoll",
                    ) { glyph ->
                        Text(
                            text = glyph.toString(),
                            style = effectiveStyle,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** Ambient 0..1 loop for a subtle live indicator dot; fixed `0f` when reduced motion is active. */
@Composable
fun rememberBreathing(periodMillis: Int = 2400): Float {
    if (rememberReducedMotion()) return 0f
    val transition = rememberInfiniteTransition(label = "breathing")
    val value by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(periodMillis / 2, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "breathingValue",
    )
    return value
}

/** Tracks system predictive-back swipe progress (0..1) while [enabled]. */
@Composable
fun rememberPredictiveBackProgress(enabled: Boolean, onBack: () -> Unit): Animatable<Float, AnimationVector1D> {
    val progress = remember { Animatable(0f) }
    val spring = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val currentOnBack by rememberUpdatedState(onBack)
    LaunchedEffect(enabled) { if (enabled) progress.snapTo(0f) }
    PredictiveBackHandler(enabled = enabled) { events ->
        try {
            events.collect { event -> progress.snapTo(event.progress) }
            currentOnBack()
        } catch (e: CancellationException) {
            progress.animateTo(0f, spring)
        }
    }
    return progress
}

/** Scales down slightly and rounds corners toward [cornerRadius] during a predictive-back swipe. */
fun Modifier.predictiveBack(progress: Float, cornerRadius: Dp = 28.dp): Modifier = graphicsLayer {
    val scale = 1f - 0.1f * progress
    scaleX = scale
    scaleY = scale
    translationX = 8.dp.toPx() * progress
    shape = RoundedCornerShape(lerp(0.dp, cornerRadius, progress))
    clip = progress > 0f
}
