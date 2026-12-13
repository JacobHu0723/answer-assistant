package com.jacob.answerassistant.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Raw colors transcribed from the confirmed prototype (`design/ui-prototype.html`).
 *
 * The palette is warm pink + cream: background `#FBF4F1` light / `#171114` dark, accent
 * `#C9527D` light / `#FF9BB8` dark. Alpha values match the prototype's rgba() stops.
 */
internal object Palette {
    val BgLight = Color(0xFFFBF4F1)
    val BgDark = Color(0xFF171114)

    val TextLight = Color(0xFF2B2227)
    val TextDark = Color(0xFFF8EFF3)

    val MutedLight = Color(0xFF7D6A72)
    val MutedDark = Color(0xFFB5A2AB)

    val AccentLight = Color(0xFFC9527D)
    val AccentDark = Color(0xFFFF9BB8)

    val AccentFillLight = Color(0xFFC9527D)
    val AccentFillDark = Color(0xFFF08AAC)

    val OnAccentLight = Color(0xFFFFFFFF)
    val OnAccentDark = Color(0xFF2B111B)

    /** rgba(201,82,125,.11) / rgba(255,155,184,.14). */
    val AccentSoftLight = Color(0x1CC9527D)
    val AccentSoftDark = Color(0x24FF9BB8)

    /** rgba(255,252,250,.64) / rgba(42,31,38,.58). */
    val CardLight = Color(0xA3FFFCFA)
    val CardDark = Color(0x942A1F26)

    val CardSolidLight = Color(0xFFFFFBF9)
    val CardSolidDark = Color(0xFF241A20)

    /** rgba(255,250,248,.58) / rgba(38,27,34,.56). */
    val GlassLight = Color(0x94FFFAF8)
    val GlassDark = Color(0x8F261B22)

    /** rgba(86,49,64,.09) / rgba(255,240,246,.09). */
    val LineLight = Color(0x17563140)
    val LineDark = Color(0x17FFF0F6)

    /** rgba(120,66,86,.10) / rgba(0,0,0,.50). */
    val ShadowLight = Color(0x1A784256)
    val ShadowDark = Color(0x80000000)

    /** rgba(120,66,86,.07) / rgba(0,0,0,.32). */
    val ShadowSoftLight = Color(0x12784256)
    val ShadowSoftDark = Color(0x52000000)

    /** rgba(160,110,130,.12) / rgba(255,255,255,.10). */
    val ChipLight = Color(0x1FA06E82)
    val ChipDark = Color(0x1AFFFFFF)

    /** rgba(0,0,0,.07) / rgba(255,255,255,.14): the flat grey that marks the selected tab. */
    val TabSelectionLight = Color(0x12000000)
    val TabSelectionDark = Color(0x24FFFFFF)

    /** inset 0 1px 0 rgba(255,255,255,.78) / rgba(255,255,255,.09). */
    val EdgeLight = Color(0xC7FFFFFF)
    val EdgeDark = Color(0x17FFFFFF)

    val GreenLight = Color(0xFF4CAF83)
    val GreenDark = Color(0xFF6FD3A2)

    val RedLight = Color(0xFFE5484D)
    val RedDark = Color(0xFFFF6B6B)

    val OrangeLight = Color(0xFFD98A3D)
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
    MeshLayer(Color(0xEBFFFFFF), 0.08f, 0.00f, 1.20f, 0.90f, 0.48f),
    MeshLayer(Color(0xD9FFD5E0), 0.88f, 0.10f, 0.95f, 0.75f, 0.56f),
    MeshLayer(Color(0xEBFFEBDB), 0.08f, 0.85f, 0.85f, 0.80f, 0.60f),
    MeshLayer(Color(0xB8ECDEFF), 0.95f, 0.92f, 0.90f, 0.80f, 0.58f),
)

private val DarkMeshLayers = listOf(
    MeshLayer(Color(0x8C602E44), 0.10f, 0.00f, 1.00f, 0.80f, 0.55f),
    MeshLayer(Color(0x7A492A4F), 0.92f, 0.14f, 0.80f, 0.70f, 0.60f),
    MeshLayer(Color(0x665A372E), 0.08f, 0.90f, 0.80f, 0.70f, 0.60f),
    MeshLayer(Color(0x75362C50), 0.95f, 0.96f, 0.90f, 0.80f, 0.58f),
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
    meshLinear = listOf(Color(0xFFFFF9F4), Color(0xFFFCEDF1), Color(0xFFF7E9F4)),
    thumbs = listOf(
        ThumbGradient(Color(0xFFFFE6ED), Color(0xFFFFD3E0)),
        ThumbGradient(Color(0xFFF1E8FF), Color(0xFFE4D7FA)),
        ThumbGradient(Color(0xFFFFF1DE), Color(0xFFFBE0D0)),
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
    meshLinear = listOf(Color(0xFF1C1318), Color(0xFF1A1217), Color(0xFF160F14)),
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
    onPrimary = Palette.OnAccentLight,
    primaryContainer = Palette.AccentSoftLight,
    onPrimaryContainer = Palette.AccentLight,
    secondary = Palette.AccentLight,
    onSecondary = Palette.OnAccentLight,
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
    onPrimary = Palette.OnAccentDark,
    primaryContainer = Palette.AccentSoftDark,
    onPrimaryContainer = Palette.AccentDark,
    secondary = Palette.AccentDark,
    onSecondary = Palette.OnAccentDark,
    background = Palette.BgDark,
    onBackground = Palette.TextDark,
    surface = Palette.CardSolidDark,
    onSurface = Palette.TextDark,
    surfaceVariant = Palette.CardDark,
    onSurfaceVariant = Palette.MutedDark,
    outline = Palette.LineDark,
    error = Palette.RedDark,
    onError = Palette.OnAccentDark,
)
