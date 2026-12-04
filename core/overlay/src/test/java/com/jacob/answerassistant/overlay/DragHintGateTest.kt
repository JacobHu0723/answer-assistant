package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.onboarding.DragHintSeenStore
import org.junit.Test

/**
 * The 按住顶部拖动 hint is an onboarding affordance: it belongs to the user's first ever answer
 * panel and must never return. Stopping the capture session used to reset an in-memory latch, so
 * every new session showed the bubble again (found on device).
 */
class DragHintGateTest {

    private class FakeStore(private var seen: Boolean = false) : DragHintSeenStore {
        override fun hasSeenDragHint(): Boolean = seen
        override fun markDragHintSeen() {
            seen = true
        }
    }

    @Test
    fun a_fresh_install_is_offered_the_hint() {
        val gate = DragHintGate(FakeStore())

        assertThat(gate.shouldOffer()).isTrue()
    }

    @Test
    fun the_hint_is_not_offered_again_after_it_was_shown() {
        val gate = DragHintGate(FakeStore())

        gate.markShown()

        assertThat(gate.shouldOffer()).isFalse()
    }

    @Test
    fun a_new_gate_on_the_same_install_still_remembers() {
        val store = FakeStore()
        DragHintGate(store).markShown()

        // A restarted process builds a brand-new controller and gate over the same persisted flag.
        val afterRestart = DragHintGate(store)

        assertThat(afterRestart.shouldOffer()).isFalse()
    }

    @Test
    fun the_hint_is_not_offered_while_the_overlay_is_hidden_for_capture() {
        val gate = DragHintGate(FakeStore())

        assertThat(gate.shouldOffer(hiddenForCapture = true)).isFalse()
        // A skipped open must not spend the once-ever flag.
        assertThat(gate.shouldOffer(hiddenForCapture = false)).isTrue()
    }
}
