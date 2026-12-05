package com.jacob.answerassistant.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelTouchZoneTest {

    @Test
    fun the_zones_split_at_the_header_and_input_edges() {
        val height = 1000
        val header = 100
        val inputZone = 150
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(0f, height, header, inputZone))
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(100f, height, header, inputZone))
        assertEquals(PanelTouchZone.BODY, panelTouchZone(101f, height, header, inputZone))
        assertEquals(PanelTouchZone.BODY, panelTouchZone(849f, height, header, inputZone))
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(850f, height, header, inputZone))
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(999f, height, header, inputZone))
    }

    @Test
    fun the_input_zone_wins_where_the_header_and_input_zones_overlap() {
        // Same precedence as the pre-selection onDown check: the composer is the bottom strip,
        // so a short panel's overlapping band belongs to the input row (70..100 here).
        assertEquals(PanelTouchZone.INPUT, panelTouchZone(80f, 120, 100, 50))
        assertEquals(PanelTouchZone.HEADER, panelTouchZone(60f, 120, 100, 50))
    }
}
