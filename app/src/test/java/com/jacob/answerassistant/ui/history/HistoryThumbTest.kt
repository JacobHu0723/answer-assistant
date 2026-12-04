package com.jacob.answerassistant.ui.history

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.db.SessionEntity
import org.junit.Test

/**
 * The history thumbnail shows the first formula letter/symbol in the card title (the prototype's
 * x², ∫, △, ∑, f(x)); a title with no formula falls back to the first character of the recognized
 * question.
 */
class HistoryThumbTest {

    private fun session(title: String, question: String = "") = SessionEntity(
        id = "s1",
        createdAt = 1,
        updatedAt = 1,
        source = "screen",
        imagePath = "",
        title = title,
        modelId = "deepseek",
        question = question,
    )

    @Test
    fun an_integral_sign_is_the_glyph() {
        assertThat(historyThumbGlyph(session("求不定积分 ∫ x·e^(2x) dx"))).isEqualTo("∫")
    }

    @Test
    fun a_summation_sign_is_the_glyph() {
        assertThat(historyThumbGlyph(session("求级数 ∑ 1/n² 的和"))).isEqualTo("∑")
    }

    @Test
    fun a_triangle_sign_is_the_glyph() {
        assertThat(historyThumbGlyph(session("在 △ABC 中，∠A = 30°"))).isEqualTo("△")
    }

    @Test
    fun a_letter_with_its_exponent_is_the_glyph() {
        assertThat(historyThumbGlyph(session("解方程 x² − 5x + 6 = 0"))).isEqualTo("x²")
    }

    @Test
    fun a_function_letter_keeps_its_argument() {
        assertThat(historyThumbGlyph(session("已知 f(x) = x³ − 3x 的单调区间"))).isEqualTo("f(x)")
    }

    @Test
    fun a_title_without_a_formula_uses_the_first_question_character() {
        assertThat(historyThumbGlyph(session("下列哪一项正确", question = "下列说法正确的是"))).isEqualTo("下")
    }

    @Test
    fun without_a_question_the_title_character_is_the_fallback() {
        assertThat(historyThumbGlyph(session("下列说法正确的是"))).isEqualTo("下")
    }

    @Test
    fun an_empty_session_falls_back_to_a_placeholder() {
        assertThat(historyThumbGlyph(session("", question = ""))).isEqualTo("?")
    }

    @Test
    fun a_leading_punctuation_mark_is_skipped_in_the_fallback() {
        assertThat(historyThumbGlyph(session("，求下列极限", question = "「求下列极限」"))).isEqualTo("求")
    }
}
