package com.jacob.answerassistant.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared design tokens. Motion values follow Spec §12.5: transform/opacity only,
 * 180ms ease-out for selection, press feedback under 100ms.
 */
object Tokens {
    val TabBarHeight: Dp = 56.dp
    val TabBarShapeRadius: Dp = 28.dp
    val TabBarBottomMargin: Dp = 16.dp
    val TabBarItemWidth: Dp = 80.dp

    /** Icon-only width while the page scrolls (Spec §12.2 / R68). */
    val TabBarCollapsedItemWidth: Dp = 56.dp
    val TabBarIconSize: Dp = 22.dp
    val TabBarHighlightRadius: Dp = 18.dp

    val GlassBorderWidth: Dp = 1.dp
    val GlassShadowElevation: Dp = 12.dp

    const val SelectionDurationMs = 180
    const val PressDurationMs = 90

    const val SelectedScale = 1.05f
    const val PressedScale = 0.97f

    /** Strong ease-out used for selection motion. */
    val EaseOut: Easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
}

/** Colors of the translucent material approximation. */
data class GlassColors(
    val fill: Color,
    val edgeHighlight: Color,
    val shadow: Color,
)

internal val LightGlassColors = GlassColors(
    fill = Palette.GlassFillLight,
    edgeHighlight = Palette.GlassEdgeLight,
    shadow = Palette.GlassShadowLight,
)

internal val DarkGlassColors = GlassColors(
    fill = Palette.GlassFillDark,
    edgeHighlight = Palette.GlassEdgeDark,
    shadow = Palette.GlassShadowDark,
)

/** Provided by AnswerTheme so components follow the selected theme, not the system. */
val LocalGlassColors = staticCompositionLocalOf { LightGlassColors }
