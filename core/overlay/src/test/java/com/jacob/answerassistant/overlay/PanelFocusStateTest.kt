package com.jacob.answerassistant.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelFocusStateTest {

    private val state = PanelFocusState()

    @Test
    fun body_press_requests_selection_focus() {
        state.onBodyDown()
        assertEquals(PanelFocusState.Reason.SELECTION, state.reason)
        assertTrue(state.isFocusable)
    }

    @Test
    fun input_press_requests_ime_focus() {
        state.onInputDown()
        assertEquals(PanelFocusState.Reason.IME, state.reason)
    }

    @Test
    fun input_blur_releases_only_its_own_reason() {
        state.onBodyDown()
        state.onInputFocus(false)
        assertEquals(PanelFocusState.Reason.SELECTION, state.reason)
    }

    @Test
    fun an_empty_selection_before_any_selection_keeps_focus() {
        // A DOWN on an existing selection collapses it and fires selectionchange(false) before
        // the new long press selects anything; that must not drop the focus we just took.
        state.onBodyDown()
        state.onSelectionChanged(false)
        assertEquals(PanelFocusState.Reason.SELECTION, state.reason)
    }

    @Test
    fun a_cleared_selection_after_a_selection_releases_focus() {
        state.onBodyDown()
        state.onSelectionChanged(true)
        state.onSelectionChanged(false)
        assertEquals(PanelFocusState.Reason.NONE, state.reason)
        assertFalse(state.isFocusable)
    }

    @Test
    fun a_selection_that_reappears_refocuses() {
        state.onBodyDown()
        state.onSelectionChanged(true)
        state.onSelectionChanged(false)
        state.onSelectionChanged(true)
        assertEquals(PanelFocusState.Reason.SELECTION, state.reason)
    }

    @Test
    fun a_header_press_releases_every_reason() {
        state.onInputDown()
        state.onHeaderDown()
        assertEquals(PanelFocusState.Reason.NONE, state.reason)
        state.onBodyDown()
        state.onHeaderDown()
        assertEquals(PanelFocusState.Reason.NONE, state.reason)
    }

    @Test
    fun an_outside_touch_releases_every_reason() {
        state.onBodyDown()
        state.onOutsideTouch()
        assertEquals(PanelFocusState.Reason.NONE, state.reason)
    }
}
