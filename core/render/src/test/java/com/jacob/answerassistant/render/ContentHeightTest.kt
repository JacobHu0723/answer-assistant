package com.jacob.answerassistant.render

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Bounds applied to renderer-reported content heights before they reach the detail layout. */
class ContentHeightTest {

    @Test
    fun negative_height_clamps_to_zero() {
        assertThat(clampContentHeight(-42)).isEqualTo(0)
    }

    @Test
    fun height_over_the_maximum_is_clamped() {
        assertThat(clampContentHeight(MAX_CONTENT_HEIGHT_PX + 1))
            .isEqualTo(MAX_CONTENT_HEIGHT_PX)
    }

    @Test
    fun height_within_bounds_is_unchanged() {
        assertThat(clampContentHeight(1_234)).isEqualTo(1_234)
    }
}
