package com.jacob.answerassistant.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.withTransform
import com.jacob.answerassistant.designsystem.theme.LocalAppColors

/**
 * The prototype's background: a warm base color under four soft elliptical radial gradients and
 * one 160° linear gradient (`--bg-image`). Drawn as brushes behind the content so every screen
 * shares the same mesh without any per-screen setup.
 *
 * CSS elliptical radial gradients are reproduced by scaling the canvas so a circular radial
 * brush becomes the layer's ellipse.
 */
@Composable
fun MeshBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val colors = LocalAppColors.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.meshBase)
            .drawBehind {
                val w = size.width
                val h = size.height
                // The linear base sits under the radial highlights, like the CSS stack order.
                drawRect(
                    brush = Brush.linearGradient(
                        colors = colors.meshLinear,
                        start = Offset(0f, 0f),
                        end = Offset(w * 0.94f, h),
                    ),
                    size = Size(w, h),
                )
                colors.meshLayers.forEach { layer ->
                    val center = Offset(w * layer.centerX, h * layer.centerY)
                    val radiusX = w * layer.radiusX
                    val radiusY = h * layer.radiusY
                    withTransform({
                        // Map a circle of radiusX onto the layer's ellipse.
                        translate(center.x, center.y)
                        scale(1f, radiusY / radiusX, pivot = Offset.Zero)
                        translate(-center.x, -center.y)
                    }) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0f to layer.color,
                                    layer.fadeStop to layer.color.copy(alpha = 0f),
                                ),
                                center = center,
                                radius = radiusX,
                            ),
                            size = Size(w, h),
                        )
                    }
                }
            },
        content = content,
    )
}
