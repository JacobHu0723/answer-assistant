package com.jacob.answerassistant.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens

/**
 * The prototype's `.card`: a translucent warm-white fill, a 1dp hairline border, a soft drop
 * shadow and a 1px inset top highlight. Used for every content card in the app.
 *
 * [glassModifier] lets the app module paint a real backdrop blur (Haze) under the highlight.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Tokens.CardRadius),
    fill: androidx.compose.ui.graphics.Color? = null,
    glassModifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAppColors.current
    val resolvedShape = shape

    Box(
        modifier = modifier
            .shadow(
                elevation = 4.dp,
                shape = resolvedShape,
                clip = false,
                ambientColor = colors.shadowSoft,
                spotColor = colors.shadowSoft,
            )
            .clip(resolvedShape)
            .background(fill ?: colors.card)
            .then(glassModifier)
            .drawWithContent {
                drawContent()
                // `inset 0 1px 0 rgba(255,255,255,.78)`: a hairline of light along the top edge.
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(
                            colors.edgeHighlight.copy(alpha = 0f),
                            colors.edgeHighlight,
                            colors.edgeHighlight.copy(alpha = 0f),
                        ),
                    ),
                    start = Offset(0f, 0.5f),
                    end = Offset(size.width, 0.5f),
                    strokeWidth = 1f,
                )
            }
            .border(width = Tokens.CardBorderWidth, color = colors.line, shape = resolvedShape),
        content = content,
    )
}

/** Solid-fill variant of [GlassCard] (`.card-solid`), used for dialogs and swipeable rows. */
@Composable
fun SolidCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Tokens.CardRadius),
    elevation: Dp = 4.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalAppColors.current
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = colors.shadowSoft,
                spotColor = colors.shadowSoft,
            )
            .clip(shape)
            .background(colors.cardSolid)
            .border(width = Tokens.CardBorderWidth, color = colors.line, shape = shape),
        content = content,
    )
}
