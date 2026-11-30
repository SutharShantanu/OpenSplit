package com.opensplit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Pixel-style animated tab item with dynamic spring bounce, adjacent shove physics,
 * and tactile haptic feedback.
 */
@Composable
fun TabAnimation(
    modifier: Modifier = Modifier,
    index: Int,
    selectedIndex: Int,
    onClick: () -> Unit,
    selectedColor: Color = MaterialTheme.colorScheme.primaryContainer,
    onSelectedColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    unselectedColor: Color = Color.Transparent,
    onUnselectedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    transformOrigin: TransformOrigin = TransformOrigin.Center,
    content: @Composable () -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    val isSelected = index == selectedIndex
    val scale = remember { Animatable(1f) }
    val offsetX = remember { Animatable(0f) }
    var hasAnimatedSelectionChange by remember { mutableStateOf(false) }

    val reduceMotion = com.opensplit.ui.theme.LocalReduceMotion.current
    val rtlSign = if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) -1f else 1f
    val animationSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val effectsSpec = androidx.compose.material3.MaterialTheme.motionScheme.fastEffectsSpec<androidx.compose.ui.graphics.Color>()

    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) selectedColor else unselectedColor,
        animationSpec = effectsSpec,
        label = "TabBackgroundColor"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) onSelectedColor else onUnselectedColor,
        animationSpec = effectsSpec,
        label = "TabContentColor"
    )

    LaunchedEffect(selectedIndex, reduceMotion) {
        if (!hasAnimatedSelectionChange || reduceMotion) {
            hasAnimatedSelectionChange = true
            scale.snapTo(1f)
            offsetX.snapTo(0f)
            return@LaunchedEffect
        }

        if (isSelected) {
            launch {
                scale.animateTo(1.06f, animationSpec = animationSpec)
                scale.animateTo(1f, animationSpec = animationSpec)
            }
        } else {
            scale.snapTo(1f)
        }

        if (!isSelected) {
            val distance = index - selectedIndex
            if (abs(distance) == 1) {
                val direction = if (distance > 0) 1 else -1
                val offsetValue = 12f * direction
                launch {
                    offsetX.animateTo(offsetValue, animationSpec = animationSpec)
                    offsetX.animateTo(0f, animationSpec = animationSpec)
                }
            } else {
                offsetX.snapTo(0f)
            }
        } else {
            offsetX.snapTo(0f)
        }
    }

    Tab(
        modifier = modifier
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .graphicsLayer {
                scaleX = scale.value
                translationX = offsetX.value * rtlSign
                this.transformOrigin = transformOrigin
            }
            .clip(CircleShape)
            .background(
                color = backgroundColor,
                shape = CircleShape
            ),
        selected = isSelected,
        text = content,
        onClick = {
            hapticFeedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        selectedContentColor = contentColor,
        unselectedContentColor = contentColor
    )
}
