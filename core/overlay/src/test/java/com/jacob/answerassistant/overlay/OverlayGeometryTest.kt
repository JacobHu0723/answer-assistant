package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Rotation geometry for the answer panel and the control pill (Spec §14, I6). Pure pixel math, so
 * the whole rotation matrix is tested without a device.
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

    /** The prototype pins `.panel` to `top: 120px`; 120dp at density 3. */
    private val topInset = 360

    private fun panel(
        x: Int = margin / 2,
        y: Int = topInset,
        screenW: Int = portraitW,
        screenH: Int = portraitH,
        contentHeight: Int? = null,
        referenceHeight: Int? = null,
    ): OverlayRect = OverlayGeometry.reanchoredPanel(
        x = x,
        y = y,
        screenW = screenW,
        screenH = screenH,
        horizontalMargin = margin,
        fraction = fraction,
        contentHeight = contentHeight,
        referenceHeight = referenceHeight,
    )

    @Test
    fun portrait_to_landscape_and_back_keeps_the_panel_size_and_top_inset() {
        // The prototype pins `.panel` to `top: 120px`, so rotation keeps the top inset rather
        // than a bottom gap.
        val portrait = panel()
        assertThat(portrait.width).isEqualTo(1056)
        assertThat(portrait.height).isEqualTo(1488)
        assertThat(portrait.x).isEqualTo(12)
        assertThat(portrait.y).isEqualTo(topInset)

        val landscape = panel(
            x = portrait.x,
            y = portrait.y,
            screenW = landscapeW,
            screenH = landscapeH,
        )
        assertThat(landscape.width).isEqualTo(2376)
        assertThat(landscape.height).isEqualTo(670)
        assertThat(landscape.y).isEqualTo(topInset)

        val back = panel(
            x = landscape.x,
            y = landscape.y,
            screenW = portraitW,
            screenH = portraitH,
        )
        assertThat(back.width).isEqualTo(1056)
        assertThat(back.height).isEqualTo(1488)
        assertThat(back.x).isEqualTo(12)
        assertThat(back.y).isEqualTo(topInset)
    }

    @Test
    fun panel_clamps_at_all_four_edges() {
        assertThat(panel(x = -500).x).isEqualTo(0)
        assertThat(panel(x = 5000).x).isEqualTo(24)
        assertThat(panel(y = -500).y).isEqualTo(0)
        // 2400 - 1488 = 912 is the lowest a full-height panel may sit.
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
    fun panel_height_is_the_526dp_reference_capped_by_sixty_two_percent() {
        // 526dp at density 3 is 1578px; on a 2400px screen 62% (1488px) is the smaller cap.
        assertThat(
            OverlayGeometry.panelHeight(portraitH, fraction, referenceHeight = 1578),
        ).isEqualTo(1488)
        // On a 3200px screen 62% is 1984px, so the prototype's 526dp reference wins.
        assertThat(
            OverlayGeometry.panelHeight(3200, fraction, referenceHeight = 1578),
        ).isEqualTo(1578)
    }

    @Test
    fun a_measured_content_height_still_respects_the_reference() {
        assertThat(
            OverlayGeometry.panelHeight(3200, fraction, referenceHeight = 1578, contentHeight = 900),
        ).isEqualTo(900)
        assertThat(
            OverlayGeometry.panelHeight(3200, fraction, referenceHeight = 1578, contentHeight = 2400),
        ).isEqualTo(1578)
    }

    @Test
    fun reanchored_panel_respects_the_reference_height() {
        // A 3200px screen allows 1984px at 62%, so the 526dp reference (1578px) is the bound.
        val tall = panel(
            y = topInset,
            screenH = 3200,
            referenceHeight = 1578,
        )
        assertThat(tall.height).isEqualTo(1578)
        assertThat(tall.y).isEqualTo(topInset)

        // The lowest a 1578px panel may sit on a 3200px screen.
        val bottom = panel(
            y = 3000,
            screenH = 3200,
            referenceHeight = 1578,
        )
        assertThat(bottom.y).isEqualTo(1622)
    }

    @Test
    fun the_drag_hint_is_centred_above_the_panel() {
        // `.drag-hint` sits centred over the panel's grab handle, its tail pointing down at it.
        val rect = OverlayGeometry.dragHintRect(
            panelX = 36,
            panelWidth = 1368,
            panelTop = 360,
            screenW = 1440,
            hintW = 750,
            hintH = 120,
            gap = 27,
        )

        assertThat(rect.x).isEqualTo(36 + (1368 - 750) / 2)
        assertThat(rect.y).isEqualTo(360 - 120 - 27)
        assertThat(rect.width).isEqualTo(750)
        assertThat(rect.height).isEqualTo(120)
    }

    @Test
    fun the_drag_hint_stays_on_screen() {
        val wide = OverlayGeometry.dragHintRect(
            panelX = 0,
            panelWidth = 300,
            panelTop = 360,
            screenW = 1440,
            hintW = 750,
            hintH = 120,
            gap = 27,
        )
        assertThat(wide.x).isEqualTo(0)

        val high = OverlayGeometry.dragHintRect(
            panelX = 36,
            panelWidth = 1368,
            panelTop = 60,
            screenW = 1440,
            hintW = 750,
            hintH = 120,
            gap = 27,
        )
        assertThat(high.y).isEqualTo(0)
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
