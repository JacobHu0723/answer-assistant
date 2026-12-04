package com.jacob.answerassistant.render

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The detail page embeds the renderer inside a glass card, so the page must not paint its own
 * background there; the floating panel keeps the page background because it floats over the
 * captured screen.
 */
class RenderVariantTest {

    @Test
    fun the_detail_variant_paints_no_background() {
        assertThat(backgroundFor(dark = false, transparent = true)).isEqualTo(0x00000000)
        assertThat(backgroundFor(dark = true, transparent = true)).isEqualTo(0x00000000)
    }

    @Test
    fun the_panel_variant_keeps_the_page_background() {
        assertThat(backgroundFor(dark = false, transparent = false)).isEqualTo(0xFFFFFFFF.toInt())
        assertThat(backgroundFor(dark = true, transparent = false)).isEqualTo(0xFF111114.toInt())
    }

    @Test
    fun the_variant_script_switches_the_page_attributes() {
        assertThat(variantScript(detail = true)).isEqualTo("window.AnswerRender.setVariant(true)")
        assertThat(variantScript(detail = false)).isEqualTo("window.AnswerRender.setVariant(false)")
    }

    @Test
    fun the_question_script_switches_the_question_card_layout() {
        assertThat(questionScript(question = true))
            .isEqualTo("window.AnswerRender.setQuestion(true)")
        assertThat(questionScript(question = false))
            .isEqualTo("window.AnswerRender.setQuestion(false)")
    }

    @Test
    fun the_transparency_script_is_independent_of_the_typography_variant() {
        // The floating panel sits on the glass surface too, but keeps the panel typography, so
        // background transparency must not imply the detail variant (prototype `.panel`).
        assertThat(transparentScript(transparent = true))
            .isEqualTo("window.AnswerRender.setTransparent(true)")
        assertThat(transparentScript(transparent = false))
            .isEqualTo("window.AnswerRender.setTransparent(false)")
    }

    @Test
    fun the_panel_renders_transparently_without_the_detail_typography() {
        val panel = AnswerRenderState(markdown = "答案", dark = false, transparent = true)
        assertThat(panel.transparent).isTrue()
        assertThat(panel.detail).isFalse()

        val detail = AnswerRenderState(markdown = "答案", dark = false, transparent = true, detail = true)
        assertThat(detail.transparent).isTrue()
        assertThat(detail.detail).isTrue()
    }
}
