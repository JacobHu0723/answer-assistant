package com.jacob.answerassistant.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Pure state transitions behind the scroll-aware tab bar (R68). The idle delay itself lives in
 * [AnswerApp]; these tests pin the rules the delay relies on.
 */
class TabBarCollapseStateTest {

    @Test
    fun scrolling_collapses_the_tab_bar_immediately() {
        val state = TabBarCollapseState()

        state.onScrolling(true)

        assertThat(state.isScrolling).isTrue()
        assertThat(state.collapsed).isTrue()
    }

    @Test
    fun expand_if_idle_does_not_expand_while_scrolling() {
        val state = TabBarCollapseState()
        state.onScrolling(true)

        state.expandIfIdle()

        assertThat(state.collapsed).isTrue()
    }

    @Test
    fun expand_if_idle_expands_once_scrolling_stopped() {
        val state = TabBarCollapseState()
        state.onScrolling(true)
        state.onScrolling(false)

        // Stopping the scroll does not expand on its own; the idle delay calls expandIfIdle.
        assertThat(state.collapsed).isTrue()

        state.expandIfIdle()

        assertThat(state.collapsed).isFalse()
    }

    @Test
    fun new_scroll_prevents_a_stale_expansion() {
        val state = TabBarCollapseState()
        state.onScrolling(true)
        state.onScrolling(false)

        // A delayed expansion from the previous idle period fires after a new scroll began.
        state.onScrolling(true)
        state.expandIfIdle()

        assertThat(state.collapsed).isTrue()
    }
}
