package com.jacob.answerassistant.ui.history

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import org.junit.Test

/**
 * The headline a history card and the detail page show: the recognized question, never the
 * answer. Sessions saved before the question column existed fall back to their stored title.
 */
class SessionTextTest {

    @Test
    fun the_recognized_question_is_the_headline() {
        assertThat(sessionHeadline(question = "解方程 x² − 5x + 6 = 0", title = "答案：x₁ = 2"))
            .isEqualTo("解方程 x² − 5x + 6 = 0")
    }

    @Test
    fun a_session_without_a_question_falls_back_to_its_title() {
        assertThat(sessionHeadline(question = "", title = "答案：A")).isEqualTo("答案：A")
    }

    @Test
    fun a_blank_question_and_title_have_no_headline() {
        assertThat(sessionHeadline(question = "  ", title = "")).isEmpty()
    }

    @Test
    fun the_detail_image_card_shows_the_recognized_question() {
        val session = SessionEntity(
            id = "s1",
            createdAt = 1,
            updatedAt = 1,
            source = "screen",
            imagePath = "",
            title = "答案：x₁ = 2",
            modelId = "deepseek",
            question = "解方程 x² − 5x + 6 = 0",
        )

        assertThat(detailQuestionText(session, emptyList())).isEqualTo("解方程 x² − 5x + 6 = 0")
    }

    @Test
    fun the_detail_card_falls_back_to_the_users_own_question() {
        // Album imports and pre-header rows have no recognized question; the user's first real
        // question is the closest stand-in, and the synthetic capture placeholder never counts.
        val session = SessionEntity(
            id = "s1",
            createdAt = 1,
            updatedAt = 1,
            source = "album",
            imagePath = "",
            title = "",
            modelId = "deepseek",
        )
        val messages = listOf(
            message("m1", "user", "请解答截图中的题目"),
            message("m2", "assistant", "答案：A"),
            message("m3", "user", "为什么选 A？"),
        )

        assertThat(detailQuestionText(session, messages)).isEqualTo("为什么选 A？")
    }

    private fun message(id: String, role: String, content: String) = MessageEntity(
        id = id,
        sessionId = "s1",
        role = role,
        content = content,
        reasoning = null,
        modelId = null,
        status = "done",
        createdAt = 0L,
    )
}
