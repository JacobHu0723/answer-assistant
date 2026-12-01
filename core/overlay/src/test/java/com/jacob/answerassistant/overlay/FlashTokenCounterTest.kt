package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The capture highlight is a token the panel content observes: every successful capture bumps it
 * exactly once and the default state never flashes (Spec §8.1).
 */
class FlashTokenCounterTest {

    @Test
    fun panel_state_defaults_to_no_flash() {
        assertThat(PanelUiState().flashToken).isEqualTo(0)
    }

    @Test
    fun counter_starts_at_zero_and_bumps_by_one() {
        val counter = FlashTokenCounter()

        assertThat(counter.token).isEqualTo(0)
        assertThat(counter.bump()).isEqualTo(1)
        assertThat(counter.bump()).isEqualTo(2)
        assertThat(counter.token).isEqualTo(2)
    }
}
