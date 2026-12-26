package com.jacob.answerassistant.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens

/** Translucent content surface with optional backdrop blur. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Tokens.CardRadius),
    fill: Color? = null,
    glassModifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier.raisedSurface(
            shape = shape,
            fill = fill ?: LocalAppColors.current.card,
            glassModifier = glassModifier,
        ),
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
    Box(
        modifier = modifier.raisedSurface(shape, LocalAppColors.current.cardSolid, elevation),
        content = content,
    )
}
