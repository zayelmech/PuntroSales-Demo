package com.imecatro.demosales.ui.theme.common

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

@Composable
fun rememberShimmerProgress(): State<Float> {
    val transition = rememberInfiniteTransition(label = "shimmer")
    return transition.animateFloat(
        initialValue = -2f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 500)),
        label = "shimmer-progress"
    )
}

fun Modifier.shimmerEffect(
    progress: State<Float>,
    colors: List<Color> = defaultShimmerColors
): Modifier = this then ShimmerElement(progress, colors)

private data class ShimmerElement(
    val progress: State<Float>,
    val colors: List<Color>
) : ModifierNodeElement<ShimmerNode>() {
    override fun create() = ShimmerNode(progress, colors)

    override fun update(node: ShimmerNode) {
        node.progress = progress
        node.colors = colors
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "shimmerEffect"
        properties["colors"] = colors
    }
}

private val defaultShimmerColors = listOf(Color(0xFFB8B5B5), Color(0xFF8F8B8B), Color(0xFFB8B5B5))

private class ShimmerNode(var progress: State<Float>, var colors: List<Color>) : Modifier.Node(), DrawModifierNode {
    private var brushSize = Size.Unspecified
    private var brushColors: List<Color> = emptyList()
    private var brush: Brush? = null

    override fun ContentDrawScope.draw() {
        if (size.width > 0f && size.height > 0f) {
            if (brushSize != size || brushColors != colors) {
                brushSize = size
                brushColors = colors
                brush = Brush.linearGradient(colors, Offset.Zero, Offset(size.width, size.height))
            }
            // Observe animation only during drawing and keep the shader between frames.
            val offsetX = progress.value * size.width
            val bounds = size
            withTransform({ translate(left = offsetX) }) {
                drawRect(brush = requireNotNull(brush), topLeft = Offset(-offsetX, 0f), size = bounds)
            }
        }
        drawContent()
    }
}
