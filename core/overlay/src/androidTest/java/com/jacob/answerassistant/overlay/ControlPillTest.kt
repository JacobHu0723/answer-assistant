package com.jacob.answerassistant.overlay

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.overlay.ui.ControlPillContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ControlPillTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun capture_button_invokes_on_capture() {
        var captures = 0
        compose.setContent {
            AnswerTheme {
                ControlPillContent(onCapture = { captures++ }, onExit = {})
            }
        }

        compose.onNodeWithTag("overlay_capture").performClick()

        assertEquals(1, captures)
    }

    @Test
    fun exit_button_invokes_on_exit() {
        var exits = 0
        compose.setContent {
            AnswerTheme {
                ControlPillContent(onCapture = {}, onExit = { exits++ })
            }
        }

        compose.onNodeWithTag("overlay_exit").performClick()

        assertEquals(1, exits)
    }

    @Test
    fun both_actions_have_content_descriptions() {
        compose.setContent {
            AnswerTheme {
                ControlPillContent(onCapture = {}, onExit = {})
            }
        }

        compose.onNodeWithContentDescription("识屏").assertExists()
        compose.onNodeWithContentDescription("退出识屏").assertExists()
    }
}
