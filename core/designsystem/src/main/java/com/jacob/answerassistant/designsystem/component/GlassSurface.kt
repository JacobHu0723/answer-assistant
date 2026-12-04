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
import com.jacob.answerassistant.designsystem.theme.LocalGlassColors
import com.jacob.answerassistant.designsystem.theme.Tokens

/**
 * Translucent material approximation for floating surfaces: tinted fill, 1dp edge highlight and
 * a soft drop shadow. The fill is the translucent tint because in-app surfaces can have a real
 * backdrop blur painted under them (Spec §12.3); overlay windows, which cannot, use
 * [com.jacob.answerassistant.designsystem.theme.GlassColors.opaqueFill] instead.
 *
 * [glassModifier] is a caller-supplied draw modifier (the app passes a real backdrop blur, R67).
 * It is drawn above the fallback fill but below the edge highlight, so a supported device shows
 * the blur while older devices keep the translucent material.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    glassModifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(Tokens.TabBarShapeRadius),
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlassColors.current

    Box(
        modifier = modifier
            .shadow(
                elevation = Tokens.GlassShadowElevation,
                shape = shape,
                clip = false,
                ambientColor = glass.shadow,
                spotColor = glass.shadow,
            )
            .clip(shape)
            .background(glass.fill)
            .then(glassModifier)
            .border(width = Tokens.GlassBorderWidth, color = glass.edgeHighlight, shape = shape),
        content = content,
    )
}
