package com.jacob.answerassistant.overlay

/** What the answer panel's temporary window focus is for. */
internal class PanelFocusState {

    enum class Reason { NONE, IME, SELECTION }

    var reason: Reason = Reason.NONE
        private set

    val isFocusable: Boolean
        get() = reason != Reason.NONE

    /** True once the current body gesture produced a non-empty selection. */
    private var selectionSeen = false

    fun onBodyDown() {
        selectionSeen = false
        reason = Reason.SELECTION
    }

    fun onInputDown() {
        selectionSeen = false
        reason = Reason.IME
    }

    fun onHeaderDown() = clear()

    fun onOutsideTouch() = clear()

    fun onInputFocus(focused: Boolean) {
        if (focused) {
            reason = Reason.IME
        } else if (reason == Reason.IME) {
            reason = Reason.NONE
        }
    }

    fun onSelectionChanged(hasSelection: Boolean) {
        if (hasSelection) {
            selectionSeen = true
            reason = Reason.SELECTION
            return
        }
        if (!selectionSeen) return
        selectionSeen = false
        if (reason == Reason.SELECTION) reason = Reason.NONE
    }

    fun clear() {
        selectionSeen = false
        reason = Reason.NONE
    }
}
