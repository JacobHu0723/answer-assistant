package com.jacob.answerassistant.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared design tokens, transcribed from the confirmed prototype (`design/ui-prototype.html`).
 *
 * Motion follows Spec §12.5: transform/opacity only, ease-out, <=300ms. The prototype's
 * `--ease-out: cubic-bezier(.23,1,.32,1)` maps to [EaseOut].
 */
object Tokens {
    // --- Tab bar -----------------------------------------------------------------------------
    val TabBarHeight: Dp = 60.dp
    val TabBarShapeRadius: Dp = 30.dp
    val TabBarBottomMargin: Dp = 16.dp
    val TabBarItemWidth: Dp = 82.dp
    val TabBarItemHeight: Dp = 52.dp
    val TabBarIconSize: Dp = 24.dp
    val TabBarHighlightRadius: Dp = 26.dp
    val TabBarPadding: Dp = 4.dp

    // --- Page frame --------------------------------------------------------------------------
    /** Screen horizontal padding (prototype `.screen { padding: 66px 20px 112px }`). */
    val PageHorizontalPadding: Dp = 20.dp

    // --- Surfaces ----------------------------------------------------------------------------
    val CardRadius: Dp = 24.dp
    val CardBorderWidth: Dp = 1.dp
    val PanelRadius: Dp = 26.dp
    val GlassBorderWidth: Dp = 1.dp
    val GlassShadowElevation: Dp = 12.dp

    // --- Buttons -----------------------------------------------------------------------------
    val ButtonHeight: Dp = 56.dp
    val ButtonRadius: Dp = 18.dp
    val ButtonHorizontalPadding: Dp = 22.dp
    val SmallButtonHeight: Dp = 40.dp
    val SmallButtonRadius: Dp = 14.dp
    val SmallButtonHorizontalPadding: Dp = 16.dp
    val DialogButtonHeight: Dp = 46.dp
    val DialogButtonRadius: Dp = 15.dp

    // --- Floating overlay --------------------------------------------------------------------
    /** Control pill: 7dp padding + 46dp buttons + 8dp gap = 60dp tall, 29dp radius. */
    val PillPadding: Dp = 7.dp
    val PillButtonSize: Dp = 46.dp
    val PillGap: Dp = 8.dp
    val PillRadius: Dp = 29.dp

    /** Answer panel: 14dp side margins, 526dp tall on the 844dp reference canvas. */
    val PanelSideMargin: Dp = 14.dp
    val PanelTopMargin: Dp = 120.dp
    val PanelReferenceHeight: Dp = 526.dp
    const val PanelHeightFraction = 0.62f

    /** Edge arrow docked to a screen edge. */
    val EdgeArrowWidth: Dp = 42.dp
    val EdgeArrowHeight: Dp = 58.dp
    /** How far the arrow stretches inward before releasing expands the panel. */
    val EdgeArrowStretchMax: Dp = 56.dp
    val EdgeArrowExpandThreshold: Dp = 34.dp

    /** Gap kept between a released floating window and the screen edges. */
    val FloatingEdgeGap: Dp = 14.dp
    /** Minimum visible width when a floating window is dragged past an edge. */
    val FloatingVisibleSliver: Dp = 64.dp

    // --- Motion ------------------------------------------------------------------------------
    const val SelectionDurationMs = 180
    const val PressDurationMs = 90
    /** Screen enter animation (`screenIn`). */
    const val ScreenEnterDurationMs = 200
    /** Floating panel / pill entrance (`panelIn`). */
    const val PanelEnterDurationMs = 280
    const val PillEnterDurationMs = 240
    /** Dock-to-edge and snap-back animation. */
    const val DockDurationMs = 220
    /** Dialog entrance (`dialogIn`). */
    const val DialogEnterDurationMs = 240
    /** Delay before the one-shot drag hint appears. */
    const val DragHintDelayMs = 500L
    /** One-shot drag hint lifetime. */
    const val DragHintDurationMs = 4_600L
    /** Capture edge flash (`captureEdge`). */
    const val CaptureFlashDurationMs = 220

    const val SelectedScale = 1.06f
    const val PressedScale = 0.97f

    /** Strong ease-out used for selection and entrance motion. */
    val EaseOut: Easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
}

/**
 * Colors of the translucent material approximation.
 *
 * [fill] is the translucent tint used inside the app, where a real backdrop blur can sit under
 * it. [opaqueFill] is the same material resolved to a solid color, for the overlay windows: an
 * overlay cannot blur what is behind it without blurring the whole screen, so a translucent fill
 * there only lets the other app's pixels show through as mud.
 */
data class GlassColors(
    val fill: Color,
    val opaqueFill: Color,
    val edgeHighlight: Color,
    val shadow: Color,
    /**
     * Lighter tint for surfaces that do get a real backdrop blur. [fill] is the prototype's
     * no-blur stop; painted over an actual blur it hides the refraction, so the blur-backed bar
     * uses this instead.
     */
    val blurFill: Color,
)

internal val LightGlassColors = GlassColors(
    fill = LightAppColors.glass,
    // The light `--glass` tint resolved to a solid warm off-white. It is a touch pinker than the
    // raw tint (which is #FFFAF8) so the panel still separates from the cream #FBF4F1 background
    // now that no blur is softening what is behind it.
    opaqueFill = Color(0xFFFFF5F6),
    edgeHighlight = LightAppColors.edgeHighlight,
    shadow = LightAppColors.shadow,
    // Enough milk to keep dark text legible over any backdrop, thin enough to let the blurred
    // mesh gradients show through.
    blurFill = Color(0x8CFFFFFF),
)

internal val DarkGlassColors = GlassColors(
    fill = DarkAppColors.glass,
    // The dark `--glass` stop with its alpha removed, so the panel keeps the prototype's hue.
    opaqueFill = Color(0xFF261B22),
    edgeHighlight = DarkAppColors.edgeHighlight,
    shadow = DarkAppColors.shadow,
    blurFill = Color(0x99261B22),
)

/** Provided by AnswerTheme so components follow the selected theme, not the system. */
val LocalGlassColors = staticCompositionLocalOf { LightGlassColors }
