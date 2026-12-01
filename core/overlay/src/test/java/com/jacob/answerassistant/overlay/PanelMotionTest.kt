package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Motion values for the answer panel are fixed by Spec §8.2/§12.5 and R69: 240ms symmetric
 * entrance/exit on a strong ease-out curve, a 180ms capture highlight, and a scale that never
 * starts or ends at zero and is dropped under reduced motion.
 */
class PanelMotionTest {

    @Test
    fun entrance_and_exit_are_symmetric_240ms_transitions() {
        assertThat(PanelMotion.EnterExitDurationMs).isEqualTo(240)
        assertThat(PanelMotion.ExitEndScale).isEqualTo(PanelMotion.EnterStartScale)
    }

    @Test
    fun capture_highlight_lasts_180ms() {
        assertThat(PanelMotion.CaptureHighlightDurationMs).isEqualTo(180)
    }

    @Test
    fun easing_matches_the_strong_ease_out_bezier() {
        assertThat(PanelMotion.EasingX1).isEqualTo(0.23f)
        assertThat(PanelMotion.EasingY1).isEqualTo(1f)
        assertThat(PanelMotion.EasingX2).isEqualTo(0.32f)
        assertThat(PanelMotion.EasingY2).isEqualTo(1f)
    }

    @Test
    fun entrance_starts_at_0_95_and_never_at_zero() {
        assertThat(PanelMotion.enterScale(reducedMotion = false)).isEqualTo(0.95f)
        assertThat(PanelMotion.exitScale(reducedMotion = false)).isEqualTo(0.95f)
        assertThat(PanelMotion.EnterStartScale).isGreaterThan(0f)
        assertThat(PanelMotion.ExitEndScale).isGreaterThan(0f)
    }

    @Test
    fun reduced_motion_drops_the_scale() {
        assertThat(PanelMotion.enterScale(reducedMotion = true)).isEqualTo(PanelMotion.FullScale)
        assertThat(PanelMotion.exitScale(reducedMotion = true)).isEqualTo(PanelMotion.FullScale)
    }
}
