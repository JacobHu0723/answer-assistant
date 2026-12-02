package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Rotation geometry for the answer panel, its minimized handle and the control pill (Spec §14,
 * I6). Pure pixel math, so the whole rotation matrix is tested without a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OverlayGeometryTest {

    private val portraitW = 1080
    private val portraitH = 2400
    private val landscapeW = 2400
    private val landscapeH = 1080
    private val margin = 24
    private val fraction = 0.62f
    private val handleSize = 132
    private val edgeInset = 24

    private fun panel(
        x: Int = margin / 2,
        y: Int = portraitH - OverlayGeometry.panelHeight(portraitH, fraction) - 24,
        previousHeight: Int = OverlayGeometry.panelHeight(portraitH, fraction),
        previousScreenH: Int = portraitH,
        screenW: Int = portraitW,
        screenH: Int = portraitH,
        contentHeight: Int? = null,
    ): OverlayRect = OverlayGeometry.reanchoredPanel(
        x = x,
        y = y,
        previousHeight = previousHeight,
        previousScreenH = previousScreenH,
        screenW = screenW,
        screenH = screenH,
        horizontalMargin = margin,
        fraction = fraction,
        contentHeight = contentHeight,
    )

    @Test
    fun portrait_to_landscape_and_back_keeps_the_panel_size_and_bottom_inset() {
        val portrait = panel()
        assertThat(portrait.width).isEqualTo(1056)
        assertThat(portrait.height).isEqualTo(1488)
        assertThat(portrait.x).isEqualTo(12)
        assertThat(portrait.y).isEqualTo(888)

        val landscape = panel(
            x = portrait.x,
            y = portrait.y,
            previousHeight = portrait.height,
            previousScreenH = portraitH,
            screenW = landscapeW,
            screenH = landscapeH,
        )
        assertThat(landscape.width).isEqualTo(2376)
        assertThat(landscape.height).isEqualTo(670)
        assertThat(landscape.y).isEqualTo(386)

        val back = panel(
            x = landscape.x,
            y = landscape.y,
            previousHeight = landscape.height,
            previousScreenH = landscapeH,
            screenW = portraitW,
            screenH = portraitH,
        )
        assertThat(back.width).isEqualTo(1056)
        assertThat(back.height).isEqualTo(1488)
        assertThat(back.x).isEqualTo(12)
        assertThat(back.y).isEqualTo(888)
    }

    @Test
    fun panel_clamps_at_all_four_edges() {
        assertThat(panel(x = -500).x).isEqualTo(0)
        assertThat(panel(x = 5000).x).isEqualTo(24)
        assertThat(panel(y = -500).y).isEqualTo(0)
        assertThat(panel(y = 3000).y).isEqualTo(912)
    }

    @Test
    fun panel_height_uses_measured_content_capped_at_sixty_two_percent() {
        assertThat(OverlayGeometry.panelHeight(portraitH, fraction, contentHeight = 900))
            .isEqualTo(900)
        assertThat(OverlayGeometry.panelHeight(portraitH, fraction, contentHeight = 2000))
            .isEqualTo(1488)
    }

    @Test
    fun panel_height_falls_back_to_the_fraction_without_a_measurement() {
        assertThat(OverlayGeometry.panelHeight(portraitH, fraction)).isEqualTo(1488)
        assertThat(OverlayGeometry.panelHeight(portraitH, fraction, contentHeight = 0))
            .isEqualTo(1488)
    }

    @Test
    fun minimized_handle_keeps_its_edge_and_clamps_y() {
        val leftTop = OverlayGeometry.minimizedHandle(
            onLeftEdge = true,
            lastPanelY = -500,
            screenW = portraitW,
            screenH = portraitH,
            handleSize = handleSize,
            edgeInset = edgeInset,
        )
        assertThat(leftTop.x).isEqualTo(0)
        assertThat(leftTop.y).isEqualTo(24)
        assertThat(leftTop.width).isEqualTo(handleSize)
        assertThat(leftTop.height).isEqualTo(handleSize)

        val leftBottom = OverlayGeometry.minimizedHandle(
            onLeftEdge = true,
            lastPanelY = 5000,
            screenW = portraitW,
            screenH = portraitH,
            handleSize = handleSize,
            edgeInset = edgeInset,
        )
        assertThat(leftBottom.y).isEqualTo(2244)

        val rightInLandscape = OverlayGeometry.minimizedHandle(
            onLeftEdge = false,
            lastPanelY = 386,
            screenW = landscapeW,
            screenH = landscapeH,
            handleSize = handleSize,
            edgeInset = edgeInset,
        )
        assertThat(rightInLandscape.x).isEqualTo(2268)
        assertThat(rightInLandscape.y).isEqualTo(386)
    }

    @Test
    fun pill_reanchors_to_the_same_edge_and_clamps_y() {
        val rightAfterRotation = OverlayGeometry.reanchoredPill(
            x = 916,
            y = 1200,
            previousScreenW = portraitW,
            screenW = landscapeW,
            screenH = landscapeH,
            viewW = 112,
            viewH = 56,
            margin = 12,
        )
        assertThat(rightAfterRotation.x).isEqualTo(2276)
        assertThat(rightAfterRotation.y).isEqualTo(1012)

        val leftAfterRotation = OverlayGeometry.reanchoredPill(
            x = 12,
            y = 1200,
            previousScreenW = portraitW,
            screenW = landscapeW,
            screenH = landscapeH,
            viewW = 112,
            viewH = 56,
            margin = 12,
        )
        assertThat(leftAfterRotation.x).isEqualTo(12)
        assertThat(leftAfterRotation.y).isEqualTo(1012)
    }

    @Test
    fun pill_clamps_y_when_the_old_position_is_off_screen() {
        val top = OverlayGeometry.reanchoredPill(
            x = 916,
            y = -400,
            previousScreenW = portraitW,
            screenW = portraitW,
            screenH = portraitH,
            viewW = 112,
            viewH = 56,
            margin = 12,
        )
        assertThat(top.y).isEqualTo(12)

        val bottom = OverlayGeometry.reanchoredPill(
            x = 916,
            y = 5000,
            previousScreenW = portraitW,
            screenW = portraitW,
            screenH = portraitH,
            viewW = 112,
            viewH = 56,
            margin = 12,
        )
        assertThat(bottom.y).isEqualTo(2332)
    }
}
