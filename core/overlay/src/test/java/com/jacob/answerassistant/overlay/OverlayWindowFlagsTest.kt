package com.jacob.answerassistant.overlay

import android.view.WindowManager
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `FLAG_LAYOUT_NO_LIMITS` is what lets the WindowManager place an overlay window outside the
 * display (AOSP `WindowLayout.computeFrames` fits a window to the display unless the flag is set),
 * so a dragged window can really hang off an edge.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OverlayWindowFlagsTest {

    private val noLimits = WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    private val notFocusable = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
    private val notTouchable = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE

    @Test
    fun enabling_adds_no_limits_and_keeps_the_other_flags() {
        val flags = OverlayWindowFlags.withNoLimits(notFocusable, enabled = true)

        assertThat(flags and noLimits).isEqualTo(noLimits)
        assertThat(flags and notFocusable).isEqualTo(notFocusable)
    }

    @Test
    fun disabling_clears_no_limits_and_keeps_the_other_flags() {
        val flags = OverlayWindowFlags.withNoLimits(
            notFocusable or notTouchable or noLimits,
            enabled = false,
        )

        assertThat(flags and noLimits).isEqualTo(0)
        assertThat(flags and notFocusable).isEqualTo(notFocusable)
        assertThat(flags and notTouchable).isEqualTo(notTouchable)
    }

    @Test
    fun disabling_is_idempotent_and_safe_on_a_clean_flag_set() {
        assertThat(OverlayWindowFlags.withNoLimits(notFocusable, enabled = false))
            .isEqualTo(notFocusable)
        assertThat(OverlayWindowFlags.withNoLimits(0, enabled = false)).isEqualTo(0)
    }
}
