package com.jacob.answerassistant.designsystem.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The floating overlay windows are opaque; the in-app glass is not.
 *
 * An overlay window cannot blur the app behind it without blurring the whole screen, so a
 * translucent fill there only lets the other app's content show through as mud. The fill is
 * therefore opaque, using the color the prototype's `backdrop-filter: blur(...)` over the pink
 * mesh resolves to. The tab bar keeps the translucent fill because Haze paints a real blur
 * behind it, and an opaque fill would hide that blur.
 */
class GlassFillTest {

    @Test
    fun the_light_overlay_fill_is_an_opaque_warm_off_white() {
        val fill = LightGlassColors.opaqueFill
        assertThat(fill).isEqualTo(Color(0xFFFFF5F6))
        assertThat(fill.alpha).isEqualTo(1f)
    }

    @Test
    fun the_dark_overlay_fill_is_an_opaque_warm_near_black() {
        val fill = DarkGlassColors.opaqueFill
        assertThat(fill).isEqualTo(Color(0xFF261B22))
        assertThat(fill.alpha).isEqualTo(1f)
    }

    @Test
    fun the_in_app_glass_stays_translucent_for_the_tab_bar_blur() {
        assertThat(LightGlassColors.fill.alpha).isLessThan(1f)
        assertThat(DarkGlassColors.fill.alpha).isLessThan(1f)
    }

    @Test
    fun the_blur_backed_fill_is_lighter_than_the_opaque_glass() {
        // A real backdrop blur sits under this fill; it must stay translucent so the blurred
        // mesh gradients remain visible instead of reading as flat paint.
        assertThat(LightGlassColors.blurFill.alpha).isGreaterThan(0f)
        assertThat(LightGlassColors.blurFill.alpha).isLessThan(1f)
        assertThat(DarkGlassColors.blurFill.alpha).isGreaterThan(0f)
        assertThat(DarkGlassColors.blurFill.alpha).isLessThan(1f)
        assertThat(LightGlassColors.blurFill.alpha)
            .isLessThan(LightGlassColors.opaqueFill.alpha)
        assertThat(DarkGlassColors.blurFill.alpha)
            .isLessThan(DarkGlassColors.opaqueFill.alpha)
    }
}
