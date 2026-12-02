package com.jacob.answerassistant.ui.history

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Draw-phase alpha mapping that hides the swipe-delete background at rest (T18g). */
class SwipeDeleteBackgroundAlphaTest {

    @Test
    fun a_resting_row_hides_the_delete_background() {
        assertThat(swipeDeleteBackgroundAlpha(0f)).isEqualTo(0f)
    }

    @Test
    fun a_full_swipe_shows_an_opaque_delete_background() {
        assertThat(swipeDeleteBackgroundAlpha(1f)).isEqualTo(1f)
    }

    @Test
    fun a_partial_swipe_fades_the_background_in() {
        assertThat(swipeDeleteBackgroundAlpha(0.25f)).isWithin(1e-6f).of(0.25f)
        assertThat(swipeDeleteBackgroundAlpha(0.5f)).isWithin(1e-6f).of(0.5f)
    }

    @Test
    fun out_of_range_progress_is_clamped() {
        assertThat(swipeDeleteBackgroundAlpha(-1f)).isEqualTo(0f)
        assertThat(swipeDeleteBackgroundAlpha(2f)).isEqualTo(1f)
    }
}
