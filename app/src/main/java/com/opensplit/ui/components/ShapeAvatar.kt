@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.opensplit.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import com.opensplit.ui.theme.ShapeCache

/** Presets from [MaterialShapes] assigned consistently by role across OpenSplit. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
object OpenSplitShapes {
    val PersonPolygon: RoundedPolygon get() = MaterialShapes.Circle
    val PersonSelectedPolygon: RoundedPolygon get() = MaterialShapes.Cookie9Sided
    val GroupPolygon: RoundedPolygon get() = MaterialShapes.Clover8Leaf
    val GroupAltPolygon: RoundedPolygon get() = MaterialShapes.Cookie9Sided
    val HeroPolygon: RoundedPolygon get() = MaterialShapes.SoftBurst
    val InsightPolygon: RoundedPolygon get() = MaterialShapes.Sunny
    val DiamondPolygon: RoundedPolygon get() = MaterialShapes.Gem
}

/**
 * [Shape] backed by an interpolated [Morph] between two normalized [RoundedPolygon]s.
 */
private class MorphPolygonShape(
    private val morph: Morph,
    private val progress: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val cubics = morph.asCubics(progress.coerceIn(0f, 1f))
        val path = Path()
        if (cubics.isNotEmpty()) {
            path.moveTo(cubics[0].anchor0X, cubics[0].anchor0Y)
            for (cubic in cubics) {
                path.cubicTo(
                    cubic.control0X, cubic.control0Y,
                    cubic.control1X, cubic.control1Y,
                    cubic.anchor1X, cubic.anchor1Y,
                )
            }
            path.close()
        }
        val matrix = Matrix().apply { scale(size.width, size.height) }
        path.transform(matrix)
        return Outline.Generic(path)
    }
}

/**
 * M3 Expressive shaped container / avatar using cached M3 polygons and optional spring [Morph]
 * animation when [morphed] toggles. Assigns shapes consistently by entity type rather than random
 * decoration.
 */
@Composable
fun ShapeAvatar(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    shape: Shape = ShapeCache.expressiveAvatar,
    morphed: Boolean? = null,
    startPolygon: RoundedPolygon = OpenSplitShapes.PersonPolygon,
    endPolygon: RoundedPolygon = OpenSplitShapes.PersonSelectedPolygon,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
    contentDescription: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduced = rememberReducedMotion()
    val morph = remember(startPolygon, endPolygon) {
        if (morphed != null) Morph(startPolygon, endPolygon) else null
    }
    val progress by animateFloatAsState(
        targetValue = if (morphed == true) 1f else 0f,
        animationSpec = if (reduced) androidx.compose.animation.core.snap()
        else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "shapeAvatarMorph",
    )
    val resolvedShape = when {
        morph == null -> shape
        else -> remember(morph, progress) { MorphPolygonShape(morph, progress) }
    }
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    Surface(
        shape = resolvedShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .size(size)
            .then(semanticsModifier),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}
