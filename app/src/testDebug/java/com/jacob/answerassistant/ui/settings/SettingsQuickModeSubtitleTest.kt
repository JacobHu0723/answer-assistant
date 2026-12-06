package com.jacob.answerassistant.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The 快速模式 subtitle describes whichever mode the switch is in (prototype `#quickModeSub`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class SettingsQuickModeSubtitleTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun the_quick_mode_subtitle_matches_the_switch() {
        var quick by mutableStateOf(true)
        composeRule.setContent {
            AnswerTheme {
                SettingsScreen(settings = AppSettings(quickMode = quick))
            }
        }
        composeRule.onNodeWithText("减少思考耗时，适合选择与填空")
            .performScrollTo()
            .assertIsDisplayed()

        quick = false
        composeRule.waitForIdle()

        composeRule.onNodeWithText("展示完整思考过程，适合复杂题目")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("减少思考耗时，适合选择与填空").assertDoesNotExist()
    }
}
