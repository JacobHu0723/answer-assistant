package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SnapMathTest {

    @Test
    fun snaps_to_nearer_edge_with_margin() {
        val p = SnapMath.snapToEdge(
            x = 900f,
            y = 1200f,
            screenW = 1080,
            screenH = 2400,
            viewW = 140,
            viewH = 56,
            margin = 12,
        )
        assertThat(p.x).isEqualTo(1080f - 140f - 12f)
        assertThat(p.y).isEqualTo(1200f)
    }

    @Test
    fun snaps_left_when_left_edge_is_nearer() {
        val p = SnapMath.snapToEdge(
            x = 30f,
            y = 600f,
            screenW = 1080,
            screenH = 2400,
            viewW = 140,
            viewH = 56,
            margin = 12,
        )
        assertThat(p.x).isEqualTo(12f)
    }

    @Test
    fun keeps_y_inside_vertical_margins() {
        val top = SnapMath.snapToEdge(900f, -50f, 1080, 2400, 140, 56, 12)
        val bottom = SnapMath.snapToEdge(900f, 2390f, 1080, 2400, 140, 56, 12)
        assertThat(top.y).isEqualTo(12f)
        assertThat(bottom.y).isEqualTo(2400f - 56f - 12f)
    }

    @Test
    fun view_taller_than_screen_does_not_invert_margins() {
        val p = SnapMath.snapToEdge(10f, 10f, 1080, 100, 140, 200, 12)
        assertThat(p.y).isEqualTo(12f)
    }

    @Test
    fun drag_near_left_edge_minimizes() =
        assertThat(SnapMath.shouldMinimizeAfterDrag(20f, 1080, 420, 24)).isTrue()

    @Test
    fun drag_near_right_edge_minimizes() =
        assertThat(SnapMath.shouldMinimizeAfterDrag(640f, 1080, 420, 24)).isTrue()

    @Test
    fun drag_in_the_middle_does_not_minimize() =
        assertThat(SnapMath.shouldMinimizeAfterDrag(300f, 1080, 420, 24)).isFalse()

    @Test
    fun drag_exactly_at_threshold_does_not_minimize() =
        assertThat(SnapMath.shouldMinimizeAfterDrag(24f, 1080, 420, 24)).isFalse()

    @Test
    fun bottom_edge_uses_the_same_threshold() {
        assertThat(SnapMath.isNearBottomEdge(2380f, 2400, 0, 24)).isTrue()
        assertThat(SnapMath.isNearBottomEdge(2300f, 2400, 44, 24)).isFalse()
        assertThat(SnapMath.isNearBottomEdge(2340f, 2400, 44, 24)).isTrue()
    }
}
