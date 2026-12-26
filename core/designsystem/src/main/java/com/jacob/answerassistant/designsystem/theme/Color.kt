package com.jacob.answerassistant.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The pink accent is reserved for selected controls. Larger surfaces let the mesh show through. */
internal object Palette {
    val BgLight = Color(0xFFF4F3F5)
    val BgDark = Color(0xFF17171E)

    val TextLight = Color(0xFF202128)
    val TextDark = Color(0xFFF7F6FA)
    val MutedLight = Color(0xFF666774)
    val MutedDark = Color(0xFFBABBC8)

    val AccentLight = Color(0xFFAC3E6D)
    val AccentDark = Color(0xFFFFABCC)
    val AccentFillLight = Color(0xFFFFD7E5)
    val AccentFillDark = Color(0xFF654058)
    val OnAccentLight = Color(0xFF472439)
    val OnAccentDark = Color(0xFFFFF3FA)
    val AccentSoftLight = Color(0x54FFCDDF)
    val AccentSoftDark = Color(0x2EFF9FC6)

    val CardLight = Color(0xA8FFFFFF)
    val CardDark = Color(0x99363843)
    val CardSolidLight = Color(0xFFFEFDFF)
    val CardSolidDark = Color(0xFF32333D)

    val GlassLight = Color(0x9EF9FCFF)
    val GlassDark = Color(0x9E2B2D39)
    val LineLight = Color(0x14525B75)
    val LineDark = Color(0x1CFFFFFF)
    val ShadowLight = Color(0x16536188)
    val ShadowDark = Color(0x45030814)
    val ShadowSoftLight = Color(0x0E536188)
    val ShadowSoftDark = Color(0x2E030814)
    val ChipLight = Color(0x1053607B)
    val ChipDark = Color(0x18FFFFFF)

    val TabSelectionLight = Color(0x13576377)
    val TabSelectionDark = Color(0x24FFFFFF)
    val EdgeLight = Color(0x5CFFFFFF)
    val EdgeDark = Color(0x18FFFFFF)

    val GreenLight = Color(0xFF34AE78)
    val GreenDark = Color(0xFF6FD3A2)
    val RedLight = Color(0xFFE5484D)
    val RedDark = Color(0xFFFF797D)
    val OrangeLight = Color(0xFFC46C23)
    val OrangeDark = Color(0xFFF0AE63)
}

/** One elliptical radial layer of the background mesh. */
data class MeshLayer(
    val color: Color,
    val centerX: Float,
    val centerY: Float,
    val radiusX: Float,
    val radiusY: Float,
    /** Fraction of the radius where the color has fully faded out. */
    val fadeStop: Float,
)

/** Start/end colors of a history thumbnail gradient. */
data class ThumbGradient(val start: Color, val end: Color)

/**
 * Extended palette beyond [androidx.compose.material3.ColorScheme]: the glass fills, chip
 * background, accent-soft highlight and the decorative background mesh that the prototype uses.
 */
data class AppColors(
    val isDark: Boolean,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentFill: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val card: Color,
    val cardSolid: Color,
    val glass: Color,
    val chip: Color,
    val line: Color,
    val tabSelection: Color,
    val edgeHighlight: Color,
    val shadow: Color,
    val shadowSoft: Color,
    val green: Color,
    val red: Color,
    val orange: Color,
    val meshBase: Color,
    val meshLayers: List<MeshLayer>,
    val meshLinear: List<Color>,
    val thumbs: List<ThumbGradient>,
)

private val LightMeshLayers = listOf(
    MeshLayer(Color(0xB6D6EAE9), 0.17f, 0.13f, 0.82f, 0.62f, 0.65f),
    MeshLayer(Color(0xABFFE1E6), 0.89f, 0.26f, 0.94f, 0.69f, 0.69f),
    MeshLayer(Color(0xC9FFF2D1), 0.39f, 0.54f, 0.75f, 0.56f, 0.66f),
    MeshLayer(Color(0xB1DBE6FF), 0.02f, 0.83f, 0.88f, 0.58f, 0.72f),
    MeshLayer(Color(0x99F7DBF1), 0.86f, 0.94f, 0.84f, 0.63f, 0.76f),
)

private val DarkMeshLayers = listOf(
    MeshLayer(Color(0x8C28474E), 0.17f, 0.13f, 0.82f, 0.62f, 0.65f),
    MeshLayer(Color(0x854C3044), 0.89f, 0.26f, 0.94f, 0.69f, 0.69f),
    MeshLayer(Color(0x663F3432), 0.39f, 0.54f, 0.75f, 0.56f, 0.66f),
    MeshLayer(Color(0x8C2B3858), 0.02f, 0.83f, 0.88f, 0.58f, 0.72f),
    MeshLayer(Color(0x80472C4D), 0.86f, 0.94f, 0.84f, 0.63f, 0.76f),
)

internal val LightAppColors = AppColors(
    isDark = false,
    text = Palette.TextLight,
    muted = Palette.MutedLight,
    accent = Palette.AccentLight,
    accentFill = Palette.AccentFillLight,
    onAccent = Palette.OnAccentLight,
    accentSoft = Palette.AccentSoftLight,
    card = Palette.CardLight,
    cardSolid = Palette.CardSolidLight,
    glass = Palette.GlassLight,
    chip = Palette.ChipLight,
    line = Palette.LineLight,
    tabSelection = Palette.TabSelectionLight,
    edgeHighlight = Palette.EdgeLight,
    shadow = Palette.ShadowLight,
    shadowSoft = Palette.ShadowSoftLight,
    green = Palette.GreenLight,
    red = Palette.RedLight,
    orange = Palette.OrangeLight,
    meshBase = Palette.BgLight,
    meshLayers = LightMeshLayers,
    meshLinear = listOf(Color(0xFFF4F4F3), Color(0xFFF7F3F1), Color(0xFFEEEFF8)),
    thumbs = listOf(
        ThumbGradient(Color(0xFFD0E3FF), Color(0xFFFFE3EC)),
        ThumbGradient(Color(0xFFDBF4F1), Color(0xFFE9DDFF)),
        ThumbGradient(Color(0xFFFFEDCB), Color(0xFFFFE2EE)),
    ),
)

internal val DarkAppColors = AppColors(
    isDark = true,
    text = Palette.TextDark,
    muted = Palette.MutedDark,
    accent = Palette.AccentDark,
    accentFill = Palette.AccentFillDark,
    onAccent = Palette.OnAccentDark,
    accentSoft = Palette.AccentSoftDark,
    card = Palette.CardDark,
    cardSolid = Palette.CardSolidDark,
    glass = Palette.GlassDark,
    chip = Palette.ChipDark,
    line = Palette.LineDark,
    tabSelection = Palette.TabSelectionDark,
    edgeHighlight = Palette.EdgeDark,
    shadow = Palette.ShadowDark,
    shadowSoft = Palette.ShadowSoftDark,
    green = Palette.GreenDark,
    red = Palette.RedDark,
    orange = Palette.OrangeDark,
    meshBase = Palette.BgDark,
    meshLayers = DarkMeshLayers,
    meshLinear = listOf(Color(0xFF191C23), Color(0xFF19181F), Color(0xFF14151F)),
    thumbs = listOf(
        ThumbGradient(Color(0xFF4A2533), Color(0xFF3A1F2B)),
        ThumbGradient(Color(0xFF33254A), Color(0xFF2A203D)),
        ThumbGradient(Color(0xFF3B2A24), Color(0xFF2E211D)),
    ),
)

/** Extended palette for the current theme; provided by [AnswerTheme]. */
val LocalAppColors = staticCompositionLocalOf { LightAppColors }

internal val LightColorScheme = lightColorScheme(
    primary = Palette.AccentLight,
    onPrimary = Color.White,
    primaryContainer = Palette.AccentSoftLight,
    onPrimaryContainer = Palette.AccentLight,
    secondary = Palette.AccentLight,
    onSecondary = Color.White,
    background = Palette.BgLight,
    onBackground = Palette.TextLight,
    surface = Palette.CardSolidLight,
    onSurface = Palette.TextLight,
    surfaceVariant = Palette.CardLight,
    onSurfaceVariant = Palette.MutedLight,
    outline = Palette.LineLight,
    error = Palette.RedLight,
    onError = Color.White,
)

internal val DarkColorScheme = darkColorScheme(
    primary = Palette.AccentDark,
    onPrimary = Palette.OnAccentLight,
    primaryContainer = Palette.AccentSoftDark,
    onPrimaryContainer = Palette.AccentDark,
    secondary = Palette.AccentDark,
    onSecondary = Palette.OnAccentLight,
    background = Palette.BgDark,
    onBackground = Palette.TextDark,
    surface = Palette.CardSolidDark,
    onSurface = Palette.TextDark,
    surfaceVariant = Palette.CardDark,
    onSurfaceVariant = Palette.MutedDark,
    outline = Palette.LineDark,
    error = Palette.RedDark,
    onError = Palette.OnAccentLight,
)
