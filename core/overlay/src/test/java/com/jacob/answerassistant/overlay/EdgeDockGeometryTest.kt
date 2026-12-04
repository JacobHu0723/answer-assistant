package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Geometry of the prototype's dock-to-edge arrow (`initFloatingDrag`, `hideTo`,
 * `initArrowDrag`). All values are pixels; the prototype works at 390x844 CSS px, so a density-3
 * screen scales the same numbers by three.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EdgeDockGeometryTest {

    private val screenW = 1080
    private val screenH = 2400

    // --- Drag bounds -------------------------------------------------------------------------

    @Test
    fun a_dragged_window_may_hang_64dp_off_each_side_and_the_bottom() {
        val sliver = 64
        // `clamp(startLeft + dx, -w + 64, size.w - 64)`.
        assertThat(OverlayGeometry.clampDragX(-5000, screenW, viewW = 342, sliver = sliver))
            .isEqualTo(-342 + sliver)
        assertThat(OverlayGeometry.clampDragX(5000, screenW, viewW = 342, sliver = sliver))
            .isEqualTo(screenW - sliver)
        assertThat(OverlayGeometry.clampDragX(400, screenW, viewW = 342, sliver = sliver))
            .isEqualTo(400)
    }

    @Test
    fun a_dragged_window_may_not_go_above_the_top_but_may_hang_below_the_bottom() {
        val sliver = 64
        // `clamp(startTop + dy, 0, size.h - 64)`.
        assertThat(OverlayGeometry.clampDragY(-5000, screenH, viewH = 600, sliver = sliver))
            .isEqualTo(0)
        assertThat(OverlayGeometry.clampDragY(5000, screenH, viewH = 600, sliver = sliver))
            .isEqualTo(screenH - sliver)
    }

    // --- Dock decision -----------------------------------------------------------------------

    @Test
    fun a_window_dragged_past_the_left_edge_docks_left() {
        // `center < 0` docks regardless of speed.
        assertThat(
            OverlayGeometry.dockSideAfterDrag(center = -10f, screenW = screenW, velocityX = 0f),
        ).isEqualTo(DockSide.Left)
    }

    @Test
    fun a_window_dragged_past_the_right_edge_docks_right() {
        assertThat(
            OverlayGeometry.dockSideAfterDrag(center = 1090f, screenW = screenW, velocityX = 0f),
        ).isEqualTo(DockSide.Right)
    }

    @Test
    fun a_fast_left_fling_docks_left_when_the_projection_crosses_35_percent() {
        // vx = -0.8 px/ms -> projected = center + vx*160.
        assertThat(
            OverlayGeometry.dockSideAfterDrag(center = 400f, screenW = screenW, velocityX = -0.8f),
        ).isEqualTo(DockSide.Left)
    }

    @Test
    fun a_fast_right_fling_docks_right_when_the_projection_crosses_65_percent() {
        assertThat(
            OverlayGeometry.dockSideAfterDrag(center = 700f, screenW = screenW, velocityX = 0.8f),
        ).isEqualTo(DockSide.Right)
    }

    @Test
    fun a_slow_drag_inside_the_screen_does_not_dock() {
        assertThat(
            OverlayGeometry.dockSideAfterDrag(center = 540f, screenW = screenW, velocityX = 0.1f),
        ).isNull()
    }

    @Test
    fun a_fast_fling_that_does_not_project_far_enough_does_not_dock() {
        // vx = -0.6 px/ms -> projected = 500 - 96 = 404, still right of 35% of 1080 (378).
        assertThat(
            OverlayGeometry.dockSideAfterDrag(center = 500f, screenW = screenW, velocityX = -0.6f),
        ).isNull()
    }

    @Test
    fun fling_velocity_is_an_exponential_average_like_the_prototype() {
        // `vx = vx * 0.7 + ((clientX - lastX) / dt) * 0.3`, px per ms.
        assertThat(OverlayGeometry.smoothedVelocity(previous = 0f, deltaX = 32f, dtMs = 16f))
            .isEqualTo(0.6f)
        assertThat(OverlayGeometry.smoothedVelocity(previous = 1f, deltaX = 0f, dtMs = 16f))
            .isEqualTo(0.7f)
        // A zero-length frame must not divide by zero.
        assertThat(OverlayGeometry.smoothedVelocity(previous = 1f, deltaX = 50f, dtMs = 0f))
            .isEqualTo(1f)
    }

    // --- Docked window and arrow -------------------------------------------------------------

    @Test
    fun a_docked_window_sits_14dp_from_its_edge_with_its_top_clamped() {
        val left = OverlayGeometry.dockedRect(
            side = DockSide.Left,
            top = 900,
            screenW = screenW,
            screenH = screenH,
            viewW = 342,
            viewH = 600,
            gap = 14,
        )
        assertThat(left.x).isEqualTo(14)
        assertThat(left.y).isEqualTo(900)

        val right = OverlayGeometry.dockedRect(
            side = DockSide.Right,
            top = 5000,
            screenW = screenW,
            screenH = screenH,
            viewW = 342,
            viewH = 600,
            gap = 14,
        )
        assertThat(right.x).isEqualTo(screenW - 342 - 14)
        assertThat(right.y).isEqualTo(screenH - 600)
    }

    @Test
    fun the_arrow_keeps_its_window_visible_using_the_prototype_offsets() {
        // Panel: `arrowOffset: 110` below the panel top.
        assertThat(
            OverlayGeometry.edgeArrowTop(windowTop = 600, offset = 110, screenH = screenH, arrowH = 174),
        ).isEqualTo(710)
        // Pill: `top + h/2 - 29`, i.e. the arrow is centred on the capsule.
        assertThat(
            OverlayGeometry.edgeArrowTop(windowTop = 600, offset = 60 / 2 - 29, screenH = screenH, arrowH = 174),
        ).isEqualTo(601)
    }

    @Test
    fun the_arrow_top_stays_on_screen() {
        assertThat(
            OverlayGeometry.edgeArrowTop(windowTop = 2390, offset = 110, screenH = screenH, arrowH = 174),
        ).isEqualTo(screenH - 174)
        assertThat(
            OverlayGeometry.edgeArrowTop(windowTop = -300, offset = 110, screenH = screenH, arrowH = 174),
        ).isEqualTo(0)
    }

    @Test
    fun the_arrow_sits_flush_against_its_edge() {
        val left = OverlayGeometry.edgeArrowRect(
            side = DockSide.Left,
            top = 710,
            screenW = screenW,
            width = 126,
            height = 174,
        )
        assertThat(left.x).isEqualTo(0)
        assertThat(left.y).isEqualTo(710)
        assertThat(left.width).isEqualTo(126)
        assertThat(left.height).isEqualTo(174)

        val right = OverlayGeometry.edgeArrowRect(
            side = DockSide.Right,
            top = 710,
            screenW = screenW,
            width = 126,
            height = 174,
        )
        assertThat(right.x).isEqualTo(screenW - 126)
    }

    // --- Arrow stretch -----------------------------------------------------------------------

    @Test
    fun pulling_the_arrow_inward_stretches_it_up_to_56dp() {
        assertThat(OverlayGeometry.stretchedArrowWidth(126, inward = 0f, maxStretch = 168))
            .isEqualTo(126)
        assertThat(OverlayGeometry.stretchedArrowWidth(126, inward = 90f, maxStretch = 168))
            .isEqualTo(216)
        assertThat(OverlayGeometry.stretchedArrowWidth(126, inward = 500f, maxStretch = 168))
            .isEqualTo(294)
    }

    @Test
    fun outward_pull_does_not_shrink_the_arrow() {
        assertThat(OverlayGeometry.stretchedArrowWidth(126, inward = -80f, maxStretch = 168))
            .isEqualTo(126)
    }

    @Test
    fun releasing_past_34dp_expands_the_docked_window() {
        assertThat(OverlayGeometry.arrowExpands(inward = 103f, threshold = 102)).isTrue()
        assertThat(OverlayGeometry.arrowExpands(inward = 102f, threshold = 102)).isFalse()
        assertThat(OverlayGeometry.arrowExpands(inward = 40f, threshold = 102)).isFalse()
    }

    // --- Rebound -----------------------------------------------------------------------------

    @Test
    fun a_release_that_does_not_dock_rebounds_14dp_inside_the_screen() {
        val offRight = OverlayGeometry.snapWithinScreen(
            x = 1000,
            y = 900,
            screenW = screenW,
            screenH = screenH,
            viewW = 342,
            viewH = 600,
            gap = 14,
        )
        assertThat(offRight.x).isEqualTo(screenW - 342 - 14)
        assertThat(offRight.y).isEqualTo(900)

        val offBottom = OverlayGeometry.snapWithinScreen(
            x = 400,
            y = 2000,
            screenW = screenW,
            screenH = screenH,
            viewW = 342,
            viewH = 600,
            gap = 14,
        )
        assertThat(offBottom.x).isEqualTo(400)
        assertThat(offBottom.y).isEqualTo(screenH - 600 - 14)
    }

    @Test
    fun a_window_wider_than_the_screen_rebounds_to_the_left_gap() {
        // `clamp(left, 14, screenW - w - 14)` collapses to the lower bound, like the prototype.
        val rect = OverlayGeometry.snapWithinScreen(
            x = 0,
            y = 0,
            screenW = screenW,
            screenH = screenH,
            viewW = screenW - 8,
            viewH = 600,
            gap = 14,
        )
        assertThat(rect.x).isEqualTo(14)
    }
}
