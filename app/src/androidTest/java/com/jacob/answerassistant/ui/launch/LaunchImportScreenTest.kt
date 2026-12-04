package com.jacob.answerassistant.ui.launch

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Compose behavior of the stateless launch screen's Android 15 whole-screen hint. */
@RunWith(AndroidJUnit4::class)
class LaunchImportScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(@StringRes id: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun no_hint_is_shown_by_default() {
        composeRule.setContent {
            AnswerTheme {
                LaunchImportScreen()
            }
        }

        composeRule.onNodeWithTag(LAUNCH_FULLSCREEN_HINT_TAG).assertDoesNotExist()
    }

    @Test
    fun capturing_shows_the_live_status_and_the_run_button_exits() {
        var exits = 0
        composeRule.setContent {
            AnswerTheme {
                LaunchImportScreen(isCapturing = true, onExit = { exits++ })
            }
        }

        composeRule.onNodeWithTag(LAUNCH_STATUS_CARD_TAG).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.launch_status_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.launch_status_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(LAUNCH_RUN_TAG).assertIsDisplayed().performClick()

        assertEquals(1, exits)
    }

    @Test
    fun idle_shows_the_idle_status_and_the_run_button_starts() {
        var starts = 0
        composeRule.setContent {
            AnswerTheme {
                LaunchImportScreen(isCapturing = false, onStartCapture = { starts++ })
            }
        }

        composeRule.onNodeWithText(string(R.string.launch_status_idle_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.launch_status_idle_body)).assertIsDisplayed()
        composeRule.onNodeWithTag(LAUNCH_RUN_TAG).assertIsDisplayed().performClick()

        assertEquals(1, starts)
    }

    @Test
    fun the_permission_strip_opens_the_settings_tab() {
        var opened = 0
        composeRule.setContent {
            AnswerTheme {
                LaunchImportScreen(onOpenPermissions = { opened++ })
            }
        }

        composeRule.onNodeWithTag(LAUNCH_PERMISSION_STRIP_TAG).assertIsDisplayed().performClick()

        assertEquals(1, opened)
    }

    @Test
    fun the_hint_explains_the_whole_screen_choice() {
        composeRule.setContent {
            AnswerTheme {
                LaunchImportScreen(showFullScreenHint = true)
            }
        }

        composeRule.onNodeWithTag(LAUNCH_FULLSCREEN_HINT_TAG).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.launch_fullscreen_hint_title))
            .assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.launch_fullscreen_hint_body))
            .assertIsDisplayed()
    }

    @Test
    fun confirming_the_hint_fires_only_the_confirm_callback() {
        var confirmed = 0
        var dismissed = 0
        composeRule.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    showFullScreenHint = true,
                    onConfirmFullScreenHint = { confirmed++ },
                    onDismissFullScreenHint = { dismissed++ },
                )
            }
        }

        composeRule.onNodeWithTag(LAUNCH_FULLSCREEN_HINT_CONFIRM_TAG).performClick()

        assertEquals(1, confirmed)
        assertEquals(0, dismissed)
    }

    @Test
    fun cancelling_the_hint_fires_the_dismiss_callback() {
        var confirmed = 0
        var dismissed = 0
        composeRule.setContent {
            AnswerTheme {
                LaunchImportScreen(
                    showFullScreenHint = true,
                    onConfirmFullScreenHint = { confirmed++ },
                    onDismissFullScreenHint = { dismissed++ },
                )
            }
        }

        composeRule.onNodeWithTag(LAUNCH_FULLSCREEN_HINT_CANCEL_TAG).performClick()

        assertEquals(0, confirmed)
        assertEquals(1, dismissed)
    }
}
