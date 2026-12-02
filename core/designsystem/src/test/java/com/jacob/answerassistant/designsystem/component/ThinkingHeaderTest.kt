package com.jacob.answerassistant.designsystem.component

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Header states of the folded thinking area (Spec §10.3). */
class ThinkingHeaderTest {

    @Test
    fun streaming_before_eight_seconds_is_thinking() {
        val header = thinkingHeader(streaming = true, elapsedSeconds = 8, reasoning = "")

        assertThat(header.title).isEqualTo(ThinkingTitle.THINKING)
        assertThat(header.elapsedSeconds).isEqualTo(8)
        assertThat(header.charCount).isEqualTo(0)
    }

    @Test
    fun streaming_after_eight_seconds_is_still_thinking() {
        val header = thinkingHeader(streaming = true, elapsedSeconds = 9, reasoning = "")

        assertThat(header.title).isEqualTo(ThinkingTitle.STILL_THINKING)
    }

    @Test
    fun a_finished_answer_uses_the_plain_thinking_label_without_time() {
        val header = thinkingHeader(streaming = false, elapsedSeconds = 12, reasoning = "先分析")

        assertThat(header.title).isEqualTo(ThinkingTitle.DONE)
        assertThat(header.elapsedSeconds).isNull()
        assertThat(header.charCount).isEqualTo(3)
    }

    @Test
    fun whitespace_is_not_counted_as_characters() {
        val header = thinkingHeader(streaming = true, elapsedSeconds = 1, reasoning = "先 分析\n")

        assertThat(header.charCount).isEqualTo(3)
    }
}
