package com.jacob.answerassistant.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens

/**
 * Liquid Glass surface for floating in-app capsules: drop shadow, backdrop blur (via
 * [glassModifier]), and a flat hairline rim.
 *
 * [glassModifier] is a caller-supplied draw modifier (the app passes a real backdrop blur, R67).
 * It is drawn above the fallback fill, so supported devices show real refraction while older
 * devices keep the translucent fallback fill. [fill] overrides the tint: a real backdrop blur
 * needs a lighter tint than the blur-less fallback, otherwise the glass reads as flat paint.
 *
 * There is deliberately no convex dome sheen and no directional specular bevel: the reference
 * keeps the capsule as blurred glass behind a 1dp edge, and a vertical highlight gradient is what
 * made the bar read as a raised lens instead of a pane of glass.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    glassModifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(Tokens.TabBarShapeRadius),
    fill: Color = LocalGlassColors.current.fill,
    shadowElevation: Dp = Tokens.GlassShadowElevation,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlassColors.current
    val isDark = LocalAppColors.current.isDark

    val rimColor = if (isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.62f)

    Box(
        modifier = modifier
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                clip = false,
                ambientColor = glass.shadow,
                spotColor = glass.shadow,
            )
            .clip(shape)
            .background(fill)
            .then(glassModifier)
            .border(width = Tokens.GlassBorderWidth, color = rimColor, shape = shape),
        content = content,
    )
}
