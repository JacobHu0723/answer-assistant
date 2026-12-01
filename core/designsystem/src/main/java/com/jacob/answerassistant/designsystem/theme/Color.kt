package com.jacob.answerassistant.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Raw color tokens from Spec §12.3.
 *
 * Background: #F7F7F8 light / #0B0B0C dark.
 * Accent: #007AFF light / #0A84FF dark.
 * Glass fill: rgba(255,255,255,0.62) light / rgba(28,28,30,0.55) dark.
 */
internal object Palette {
    val BackgroundLight = Color(0xFFF7F7F8)
    val BackgroundDark = Color(0xFF0B0B0C)

    val AccentLight = Color(0xFF007AFF)
    val AccentDark = Color(0xFF0A84FF)

    val OnBackgroundLight = Color(0xFF1C1C1E)
    val OnBackgroundDark = Color(0xFFF5F5F7)

    val MutedLight = Color(0xFF6E6E73)
    val MutedDark = Color(0xFFA1A1A6)

    // 62% white and 55% near-black, per Spec §12.3.
    val GlassFillLight = Color(0x9EFFFFFF)
    val GlassFillDark = Color(0x8C1C1C1E)

    val GlassEdgeLight = Color(0x66FFFFFF)
    val GlassEdgeDark = Color(0x26FFFFFF)

    val GlassShadowLight = Color(0x14000000)
    val GlassShadowDark = Color(0x80000000)
}

internal val LightColorScheme = lightColorScheme(
    primary = Palette.AccentLight,
    onPrimary = Color.White,
    secondary = Palette.AccentLight,
    onSecondary = Color.White,
    background = Palette.BackgroundLight,
    onBackground = Palette.OnBackgroundLight,
    surface = Palette.BackgroundLight,
    onSurface = Palette.OnBackgroundLight,
    surfaceVariant = Color(0xFFEFEFF0),
    onSurfaceVariant = Palette.MutedLight,
    outline = Color(0xFFD1D1D6),
)

internal val DarkColorScheme = darkColorScheme(
    primary = Palette.AccentDark,
    onPrimary = Color.White,
    secondary = Palette.AccentDark,
    onSecondary = Color.White,
    background = Palette.BackgroundDark,
    onBackground = Palette.OnBackgroundDark,
    surface = Palette.BackgroundDark,
    onSurface = Palette.OnBackgroundDark,
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Palette.MutedDark,
    outline = Color(0xFF3A3A3C),
)
