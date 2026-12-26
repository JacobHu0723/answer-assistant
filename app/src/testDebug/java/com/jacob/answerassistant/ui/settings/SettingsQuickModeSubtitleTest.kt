package com.jacob.answerassistant.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Only the switch state changes in this row, even when the overlay initiates the change. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class SettingsQuickModeSubtitleTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun the_subtitle_stays_fixed_when_the_switch_or_external_state_changes() {
        var quick by mutableStateOf(true)
        composeRule.setContent {
            AnswerTheme {
                SettingsScreen(settings = AppSettings(quickMode = quick), onSetQuickMode = { quick = it })
            }
        }
        val subtitle = composeRule.onNodeWithText("减少思考耗时，适合选择与填空")
        val toggle = composeRule.onNodeWithTag(SETTINGS_QUICK_MODE_TAG)
        subtitle.performScrollTo().assertIsDisplayed()
        toggle.assertIsOn().performClick()
        toggle.assertIsOff()
        subtitle.assertIsDisplayed()
        composeRule.onNodeWithText("展示完整思考过程，适合复杂题目").assertDoesNotExist()
        composeRule.runOnIdle { quick = true }
        toggle.assertIsOn()
        subtitle.assertIsDisplayed()
    }
}
