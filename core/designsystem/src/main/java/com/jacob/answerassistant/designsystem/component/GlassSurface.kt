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
 * Translucent material approximation for floating surfaces: tinted fill,
 * 1dp edge highlight and a soft drop shadow. Android cannot blur other apps'
 * pixels, so this stands in for real backdrop blur (Spec §12.3).
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val glass = LocalGlassColors.current
    val shape = RoundedCornerShape(Tokens.TabBarShapeRadius)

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
            .border(width = Tokens.GlassBorderWidth, color = glass.edgeHighlight, shape = shape),
        content = content,
    )
}
