package com.jacob.answerassistant.ui.feedback

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jacob.answerassistant.MainActivity
import com.jacob.answerassistant.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Navigate the real back stack. No picker, public consent or network submission. */
@RunWith(AndroidJUnit4::class)
class FeedbackNavigationDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun feedback_and_history_return_to_their_parent_with_the_draft_and_settings_position_intact() {
        val settings = compose.onNodeWithTag("tab_settings")
        settings.performClick()
        val feedback = compose.onNodeWithText("问题反馈")
        // Bring the row above the floating tab bar, not just to the edge of the viewport.
        compose.onNodeWithText(compose.activity.getString(R.string.settings_privacy_notice)).performScrollTo()
        feedback.assertIsDisplayed().performClick()
        val input = compose.onNodeWithTag("feedback_text")
        compose.waitUntil(6_000) { runCatching { input.assertIsDisplayed() }.isSuccess }
        input.performTextInput("仅本地测试")
        compose.onNodeWithContentDescription("我的反馈").performClick()
        compose.onNodeWithText("我的反馈").assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        input.assertTextContains("仅本地测试")
        compose.onNodeWithText("提交").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithContentDescription("返回").performClick()
        feedback.assertIsDisplayed()
        settings.assertIsDisplayed()
        feedback.performClick()
        input.assertTextContains("")
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settings.assertIsDisplayed()
    }
}
