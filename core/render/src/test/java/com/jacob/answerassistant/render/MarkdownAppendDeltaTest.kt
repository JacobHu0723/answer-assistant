package com.jacob.answerassistant.render

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Decides whether a new Markdown document is an append over the previous one. Streaming only
 * appends; anything else (new session, regenerate reset, history navigation) must replace.
 */
class MarkdownAppendDeltaTest {

    @Test
    fun a_longer_document_with_the_same_prefix_returns_the_suffix() {
        assertThat(markdownAppendDelta("答案：", "答案：A")).isEqualTo("A")
    }

    @Test
    fun an_identical_document_has_no_delta() {
        assertThat(markdownAppendDelta("答案：A", "答案：A")).isNull()
    }

    @Test
    fun a_replaced_document_has_no_delta() {
        assertThat(markdownAppendDelta("旧答案", "新答案")).isNull()
    }

    @Test
    fun a_shorter_document_has_no_delta() {
        assertThat(markdownAppendDelta("答案：A", "答案")).isNull()
    }

    @Test
    fun growing_from_empty_returns_the_whole_document() {
        assertThat(markdownAppendDelta("", "答案：A")).isEqualTo("答案：A")
    }
}
