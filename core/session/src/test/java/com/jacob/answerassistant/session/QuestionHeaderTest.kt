package com.jacob.answerassistant.session

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The capture prompt opens every answer with `【题目】<question>`. The history card is titled with
 * that question instead of the answer, and the header line itself must never reach the answer
 * body the user reads.
 */
class QuestionHeaderTest {

    @Test
    fun a_marker_first_line_becomes_the_question_and_leaves_the_body() {
        val split = splitQuestionHeader(
            "【题目】解方程 x² − 5x + 6 = 0\n答案：x₁ = 2，x₂ = 3",
            atEnd = false,
        )

        assertThat(split.question).isEqualTo("解方程 x² − 5x + 6 = 0")
        assertThat(split.body).isEqualTo("答案：x₁ = 2，x₂ = 3")
    }

    @Test
    fun a_partial_marker_is_held_back_until_the_first_line_completes() {
        assertThat(splitQuestionHeader("【题", atEnd = false).body).isEmpty()
        assertThat(splitQuestionHeader("【题", atEnd = false).question).isNull()
        assertThat(splitQuestionHeader("【", atEnd = false).body).isEmpty()
    }

    @Test
    fun a_first_line_that_is_not_a_marker_is_left_as_the_body() {
        val split = splitQuestionHeader("答案：A\n解析内容", atEnd = false)

        assertThat(split.question).isNull()
        assertThat(split.body).isEqualTo("答案：A\n解析内容")
    }

    @Test
    fun an_empty_marker_question_is_dropped_but_the_body_stays() {
        val split = splitQuestionHeader("【题目】\n答案：A", atEnd = false)

        assertThat(split.question).isNull()
        assertThat(split.body).isEqualTo("答案：A")
    }

    @Test
    fun a_single_line_header_is_recognised_only_when_the_stream_ends() {
        assertThat(splitQuestionHeader("【题目】解方程", atEnd = false).question).isNull()
        assertThat(splitQuestionHeader("【题目】解方程", atEnd = false).body).isEmpty()

        val done = splitQuestionHeader("【题目】解方程", atEnd = true)
        assertThat(done.question).isEqualTo("解方程")
        assertThat(done.body).isEmpty()
    }

    @Test
    fun leading_blank_lines_before_the_marker_are_ignored() {
        val split = splitQuestionHeader("\n\n【题目】x + 1 = 0\n答案：x = −1", atEnd = false)

        assertThat(split.question).isEqualTo("x + 1 = 0")
        assertThat(split.body).isEqualTo("答案：x = −1")
    }

    @Test
    fun the_blank_line_after_the_header_is_not_kept_in_the_body() {
        val split = splitQuestionHeader("【题目】x + 1 = 0\n\n答案：x = −1", atEnd = false)

        assertThat(split.body).isEqualTo("答案：x = −1")
    }
}
