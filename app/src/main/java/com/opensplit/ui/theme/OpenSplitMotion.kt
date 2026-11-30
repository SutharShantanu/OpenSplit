package com.opensplit.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset

/**
 * Material 3 Expressive transition patterns matching Google Pixel standards.
 *
 * Utilizes emphasized decelerate and accelerate easing curves, half-width horizontal
 * slides, subtle scale-ins, and layered fades to mirror Pixel native screen choreography.
 */
object OpenSplitMotion {

    /** Emphasized standard easing (0.2, 0.0, 0.0, 1.0) */
    val EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Emphasized decelerate easing for incoming elements (0.05, 0.7, 0.1, 1.0) */
    val EmphasizedDecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** Emphasized accelerate easing for outgoing elements (0.3, 0.0, 0.8, 0.15) */
    val EmphasizedAccelerateEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** Total duration of an expressive transition (ms). */
    const val DurationMs = 400

    /**
     * Set by OpenSplitTheme. Transitions are built outside composition (NavHost and
     * AnimatedContent spec lambdas), so they read this instead of a CompositionLocal.
     */
    @Volatile var reduced = false

    private val none: ContentTransform get() = EnterTransition.None togetherWith ExitTransition.None

    /**
     * **Fade through** — for switching between peers with no spatial relationship, such as
     * bottom-navigation destinations or filter tabs.
     */
    fun fadeThrough(reduced: Boolean = this.reduced): ContentTransform = if (reduced) none else
        (
            fadeIn(animationSpec = ExpressiveEffectsSpring) + scaleIn(
                initialScale = 0.94f,
                animationSpec = ExpressiveSpring
            )
        ) togetherWith fadeOut(animationSpec = ExpressiveEffectsFastSpring)

    /**
     * **Shared axis (X)** — for hierarchical navigation with forward/backward flow.
     * Uses M3 Expressive spatial & effects springs with layered scale depth.
     */
    fun sharedAxisX(forward: Boolean = true, reduced: Boolean = this.reduced): ContentTransform {
        if (reduced) return none
        val enterOffsetMultiplier = if (forward) 0.40f else -0.20f
        val exitOffsetMultiplier = if (forward) -0.20f else 0.40f
        val enterScale = if (forward) 0.94f else 0.96f
        val exitScale = if (forward) 0.96f else 0.94f

        return (
            slideInHorizontally(
                animationSpec = ExpressiveOffsetSpring,
                initialOffsetX = { (it * enterOffsetMultiplier).toInt() }
            ) + scaleIn(
                animationSpec = ExpressiveSpring,
                initialScale = enterScale,
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            ) + fadeIn(animationSpec = ExpressiveEffectsSpring)
        ) togetherWith (
            slideOutHorizontally(
                animationSpec = ExpressiveOffsetSpring,
                targetOffsetX = { (it * exitOffsetMultiplier).toInt() }
            ) + scaleOut(
                animationSpec = ExpressiveSpring,
                targetScale = exitScale,
                transformOrigin = TransformOrigin(0.5f, 0.5f)
            ) + fadeOut(animationSpec = ExpressiveEffectsFastSpring)
        )
    }

    /** Spatial spring matching M3 Expressive default spatial motion (damping 0.8, stiffness 380). */
    val ExpressiveSpring = spring<Float>(
        dampingRatio = 0.8f,
        stiffness = 380f
    )

    private val ExpressiveOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.8f,
        stiffness = 380f
    )

    private val ExpressiveEffectsSpring = spring<Float>(
        dampingRatio = 1.0f,
        stiffness = 800f
    )

    private val ExpressiveEffectsFastSpring = spring<Float>(
        dampingRatio = 1.0f,
        stiffness = 1600f
    )
}
