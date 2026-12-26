package com.jacob.answerassistant.designsystem.component

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens

/** Only the floating bar catches a faint glint at its upper left, fading before the midpoint. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    glassModifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Tokens.TabBarShapeRadius),
    fill: Color = LocalGlassColors.current.fill,
    shadowElevation: Dp = Tokens.GlassShadowElevation,
    content: @Composable BoxScope.() -> Unit,
) {
    val edge = LocalGlassColors.current.edgeHighlight
    val glint = Brush.linearGradient(0f to edge, 0.38f to edge.copy(alpha = 0f))
    Box(
        modifier = modifier
            .raisedSurface(shape, fill, shadowElevation, glassModifier)
            .border(Dp.Hairline, glint, shape),
        content = content,
    )
}
