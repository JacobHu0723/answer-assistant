package com.jacob.answerassistant.ui.history

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.designsystem.theme.Tokens
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Geometry of the empty-history CTA.
 *
 * The prototype's `.btn-sm` is `padding: 0 16px`, so the button is the label plus 32dp wide and
 * 40dp tall. It is the only content-width [com.jacob.answerassistant.designsystem.component.AppButton],
 * so a missing horizontal padding collapses it to the bare glyphs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class EmptyHistoryButtonGeometryTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun the_go_capture_button_pads_its_label_by_16dp_on_each_side() {
        compose.setContent {
            AnswerTheme {
                HistoryScreen(sessions = emptyList())
            }
        }

        val button = compose.onNodeWithTag(HISTORY_GO_CAPTURE_TAG).getUnclippedBoundsInRoot()
        val label = compose
            .onNodeWithText("去识屏", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertEquals(
            "the button must be 40dp tall",
            Tokens.SmallButtonHeight.value,
            (button.bottom - button.top).value,
            0.5f,
        )
        assertEquals(
            "the label must be inset 16dp from the button's left edge",
            16f,
            (label.left - button.left).value,
            0.5f,
        )
        assertEquals(
            "the label must be inset 16dp from the button's right edge",
            16f,
            (button.right - label.right).value,
            0.5f,
        )
    }
}
