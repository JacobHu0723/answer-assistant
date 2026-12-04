package com.jacob.answerassistant.ui.launch

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Android 15 whole-screen hint is a `AppDialog`: the prototype's 318dp card with its 46dp
 * action buttons. A Material3 `AlertDialog` drew a differently shaped card with 40dp text
 * buttons, which read as a foreign dialog next to 清空历史 / 发现新版本.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class FullScreenHintDialogTest {

    @get:Rule
    val compose = createComposeRule()

    private fun string(id: Int) =
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getString(id)

    private fun setHint() {
        compose.setContent {
            AnswerTheme { LaunchImportScreen(showFullScreenHint = true) }
        }
    }

    @Test
    fun the_hint_uses_the_shared_dialog_card_width() {
        setHint()

        val card = compose.onNodeWithTag(LAUNCH_FULLSCREEN_HINT_TAG).getUnclippedBoundsInRoot()

        assertEquals(318f, (card.right - card.left).value, 1f)
    }

    @Test
    fun the_actions_are_the_shared_46dp_dialog_buttons() {
        setHint()

        val confirm = compose.onNodeWithTag(LAUNCH_FULLSCREEN_HINT_CONFIRM_TAG)
            .getUnclippedBoundsInRoot()
        val cancel = compose.onNodeWithTag(LAUNCH_FULLSCREEN_HINT_CANCEL_TAG)
            .getUnclippedBoundsInRoot()

        assertEquals(46f, (confirm.bottom - confirm.top).value, 1f)
        assertEquals(46f, (cancel.bottom - cancel.top).value, 1f)
        assertEquals(
            "both actions share the row equally",
            (confirm.right - confirm.left).value,
            (cancel.right - cancel.left).value,
            1f,
        )
    }

    @Test
    fun the_hint_keeps_its_copy_and_callbacks() {
        var confirmed = 0
        compose.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    showFullScreenHint = true,
                    onConfirmFullScreenHint = { confirmed++ },
                )
            }
        }

        compose.onNodeWithText(string(R.string.launch_fullscreen_hint_title)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.launch_fullscreen_hint_body)).assertIsDisplayed()

        compose.onNodeWithTag(LAUNCH_FULLSCREEN_HINT_CONFIRM_TAG).performClick()

        assertEquals(1, confirmed)
    }
}
