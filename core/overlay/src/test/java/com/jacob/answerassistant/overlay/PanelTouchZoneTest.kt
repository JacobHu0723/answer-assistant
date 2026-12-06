package com.jacob.answerassistant.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelTouchZoneTest {

    @Test
    fun the_zones_split_at_the_header_and_input_edges() {
        val height = 1000
        val header = 100
        val inputTop = 850
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(0f, height, header, 150, 850f))
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(100f, height, header, 150, 850f))
        assertEquals(PanelTouchZone.BODY, panelTouchZone(101f, height, header, 150, 850f))
        assertEquals(PanelTouchZone.BODY, panelTouchZone(849f, height, header, 150, 850f))
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(850f, height, header, 150, 850f))
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(999f, height, header, 150, 850f))
    }

    @Test
    fun the_input_zone_wins_where_the_header_and_input_zones_overlap() {
        // Same precedence as the pre-selection onDown check: the composer is the bottom strip,
        // so a short panel's overlapping band belongs to the input row (70..100 here).
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(80f, 120, 100, 50, inputTopPx = 70f))
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(60f, 120, 100, 50, inputTopPx = 70f))
    }

    @Test
    fun an_unmeasured_composer_falls_back_to_the_fixed_input_band() {
        // Before the first layout reports the composer's top, the panel keeps the old 96dp guess
        // so a touch that races the first frame still lands in the input row.
        val height = 1000
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(910f, height, 100, 96))
        assertEquals(PanelTouchZone.BODY, panelTouchZone(900f, height, 100, 96))
        // A stale top outside the panel is not trusted either.
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(910f, height, 100, 96, inputTopPx = 0f))
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(910f, height, 100, 96, inputTopPx = 5000f))
    }

    @Test
    fun the_error_actions_band_never_takes_focus() {
        // The retry / switch-model row sits just above the composer and is taller than the old
        // fixed input band. Pressing it must not make the panel focusable (Spec §2), so the band
        // reports HEADER: release any focus, never take new focus.
        val height = 1000
        val inputTop = 935
        val errorTop = 860
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(870f, height, 100, 96, 935f, 860f))
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(930f, height, 100, 96, 935f, 860f))
        // The answer body above the error row still selects.
        assertEquals(PanelTouchZone.BODY, panelTouchZone(859f, height, 100, 96, 935f, 860f))
        // Without an error row the same band is ordinary answer text.
        assertEquals(PanelTouchZone.BODY, panelTouchZone(870f, height, 100, 96, 935f))
    }
}
