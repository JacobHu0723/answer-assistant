package com.jacob.answerassistant.ui.history

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.render.ANSWER_WEBVIEW_TAG
import com.jacob.answerassistant.session.SessionState
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The detail page's image card shows the recognized question as text; the original screenshot is
 * only opened from the card's bottom-right image button.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class DetailQuestionCardTest {

    @get:Rule
    val compose = createComposeRule()

    private fun session(imagePath: String) = SessionEntity(
        id = "s1",
        createdAt = 1,
        updatedAt = 1,
        source = "screen",
        imagePath = imagePath,
        title = "答案：x₁ = 2，x₂ = 3",
        modelId = "deepseek",
        question = "解方程 x² − 5x + 6 = 0",
    )

    private fun existingImage(): File {
        val file = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "detail-question-card.webp",
        )
        file.writeBytes(byteArrayOf(0))
        return file
    }

    @Test
    fun reopening_a_failed_answer_marks_it_incomplete_even_without_a_live_error() {
        compose.setContent {
            AnswerTheme {
                SessionDetailScreen(
                    session = session(""),
                    messages = listOf(MessageEntity("a", "s1", "assistant", "半截", null, null, "error", 1L)),
                    state = SessionState.Idle,
                    isLoaded = true,
                    onBack = {},
                    onSend = {},
                    onStop = {},
                    onRegenerate = {},
                )
            }
        }
        compose.onNodeWithText("回答未完成").assertExists()
        compose.onNodeWithText("已停止").assertDoesNotExist()
    }

    @Test
    fun the_card_shows_the_recognized_question_not_the_screenshot() {
        val image = existingImage()
        try {
            compose.setContent {
                AnswerTheme { OriginalImageCard(session = session(image.absolutePath), question = "解方程 x² − 5x + 6 = 0", dark = false) }
            }

            compose.onNodeWithText("解方程 x² − 5x + 6 = 0").assertIsDisplayed()
            // The screenshot itself is not painted into the card; the button opens it.
            compose.onNodeWithTag(DETAIL_IMAGE_PREVIEW_TAG).assertDoesNotExist()
        } finally {
            image.delete()
        }
    }

    @Test
    fun the_image_button_opens_the_original_screenshot() {
        val image = existingImage()
        try {
            compose.setContent {
                AnswerTheme { OriginalImageCard(session = session(image.absolutePath), question = "解方程 x² − 5x + 6 = 0", dark = false) }
            }

            compose.onNodeWithTag(DETAIL_IMAGE_ZOOM_TAG).performClick()

            compose.onNodeWithTag(DETAIL_IMAGE_PREVIEW_TAG).assertIsDisplayed()
        } finally {
            image.delete()
        }
    }

    @Test
    fun a_deleted_screenshot_keeps_the_question_and_hides_the_button() {
        compose.setContent {
            AnswerTheme { OriginalImageCard(session = session("missing/does-not-exist.webp"), question = "解方程 x² − 5x + 6 = 0", dark = false) }
        }

        compose.onNodeWithText("解方程 x² − 5x + 6 = 0").assertIsDisplayed()
        compose.onNodeWithTag(DETAIL_IMAGE_MISSING_TAG).assertIsDisplayed()
        compose.onNodeWithTag(DETAIL_IMAGE_ZOOM_TAG).assertDoesNotExist()
    }

    @Test
    fun a_question_with_math_is_rendered_by_the_katex_page() {
        compose.setContent {
            AnswerTheme {
                OriginalImageCard(
                    session = session("missing/does-not-exist.webp"),
                    question = "求等比级数 \$\\sum_{k=0}^{\\infty} q^k\$ 的和",
                    dark = false,
                )
            }
        }

        // The card stands in for the screenshot, so a math question must go through the same
        // renderer as the answer instead of showing raw `$…$` source.
        compose.onNodeWithTag(ANSWER_WEBVIEW_TAG).assertExists()
    }

    @Test
    fun a_plain_question_is_left_aligned_at_the_answer_card_line_height() {
        compose.setContent {
            AnswerTheme {
                OriginalImageCard(
                    session = session("missing/does-not-exist.webp"),
                    question = "解方程 x² − 5x + 6 = 0",
                    dark = false,
                )
            }
        }

        val node = compose.onNodeWithText("解方程 x² − 5x + 6 = 0").fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val layout = layouts.single()

        // The plain-sentence path must match the KaTeX path beside it: left-aligned, and the
        // answer card's 15.5px × 1.75 paragraph rhythm.
        assertThat(layout.layoutInput.style.textAlign).isEqualTo(TextAlign.Left)
        assertThat(layout.layoutInput.style.lineHeight).isEqualTo(27.125.sp)
    }
}
