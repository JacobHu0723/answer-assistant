package com.jacob.answerassistant.ui.history

import androidx.compose.material3.SwipeToDismissBoxValue
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Visibility mapping that hides the swipe-delete background at rest (T18g).
 *
 * Keyed on the dismiss direction, not on `progress`: in Material3 1.3.1 the resting anchored
 * offset can be unset, producing a NaN/1f progress that renders the background opaque.
 */
class SwipeDeleteBackgroundAlphaTest {

    @Test
    fun a_settled_row_hides_the_delete_background() {
        assertThat(swipeDeleteBackgroundAlpha(SwipeToDismissBoxValue.Settled)).isEqualTo(0f)
    }

    @Test
    fun a_leftward_swipe_shows_the_delete_background() {
        assertThat(swipeDeleteBackgroundAlpha(SwipeToDismissBoxValue.EndToStart)).isEqualTo(1f)
    }

    @Test
    fun a_rightward_swipe_shows_the_delete_background() {
        assertThat(swipeDeleteBackgroundAlpha(SwipeToDismissBoxValue.StartToEnd)).isEqualTo(1f)
    }
}
