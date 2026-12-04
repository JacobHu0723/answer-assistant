package com.jacob.answerassistant.overlay

import com.jacob.answerassistant.data.onboarding.DragHintSeenStore

/**
 * Decides whether the one-shot 按住顶部拖动 hint may be shown.
 *
 * The prototype latches `dragHintSeen` for the page's lifetime; the app wants once per
 * installation, so the latch is the persisted [DragHintSeenStore]. The gate adds the two runtime
 * conditions the controller knows about: a panel opened during a capture is hidden, and a hint
 * whose window could not be added must not spend the flag, so the next real open still gets it.
 */
class DragHintGate(private val store: DragHintSeenStore) {

    /** True while the hint has never been shown on this installation. */
    fun shouldOffer(hiddenForCapture: Boolean = false): Boolean =
        !hiddenForCapture && !store.hasSeenDragHint()

    /**
     * Records that the bubble actually went on screen.
     *
     * @param shown whether [DragHintWindow.show] added the window; a failed add keeps the hint
     *   available for the next open.
     */
    fun markShown(shown: Boolean = true) {
        if (shown) store.markDragHintSeen()
    }
}
