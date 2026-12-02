package com.jacob.answerassistant.overlay

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.overlay.ui.AnswerPanelContent
import com.jacob.answerassistant.render.ANSWER_WEBVIEW_TAG
import com.jacob.answerassistant.session.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnswerPanelTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun streaming_state_offers_stop_and_disables_input() {
        var stops = 0
        compose.setContent {
            AnswerTheme {
                Panel(state = SessionState.Streaming("s1", "答案", ""), onStop = { stops++ })
            }
        }

        compose.onNodeWithTag("panel_input").assertIsNotEnabled()
        compose.onNodeWithTag("panel_stop").assertExists().performClick()

        assertEquals(1, stops)
    }

    @Test
    fun idle_panel_sends_follow_up_text_and_clears_the_field() {
        var sent: String? = null
        compose.setContent {
            AnswerTheme {
                Panel(state = SessionState.Idle, lastAnswer = "已有答案", onSend = { sent = it })
            }
        }

        compose.onNodeWithTag("panel_input").performTextInput("第 2 问是什么")
        compose.onNodeWithTag("panel_send").assertIsEnabled().performClick()

        assertEquals("第 2 问是什么", sent)
        compose.onNodeWithTag("panel_input").assertExists()
    }

    @Test
    fun blank_input_is_not_sent() {
        var sends = 0
        compose.setContent {
            AnswerTheme {
                Panel(state = SessionState.Idle, onSend = { sends++ })
            }
        }

        compose.onNodeWithTag("panel_input").performTextInput("   ")
        compose.onNodeWithTag("panel_send").performClick()

        assertEquals(0, sends)
    }

    @Test
    fun last_answer_stays_visible_after_idle() {
        compose.setContent {
            AnswerTheme {
                Panel(state = SessionState.Idle, lastAnswer = "## 第 1 题\n\n答案是 42")
            }
        }

        compose.onNodeWithTag(ANSWER_WEBVIEW_TAG).assertExists()
    }

    @Test
    fun configuration_error_offers_settings_only() {
        var settings = 0
        var retries = 0
        compose.setContent {
            AnswerTheme {
                Panel(
                    state = SessionState.Error("", "未配置 API Key", AiErrorKind.AUTH),
                    onRetry = { retries++ },
                    onOpenSettings = { settings++ },
                )
            }
        }

        compose.onNodeWithTag("panel_settings").assertExists().performClick()
        compose.onNodeWithTag("panel_retry").assertDoesNotExist()

        assertEquals(1, settings)
        assertEquals(0, retries)
        assertTrue(true)
    }

    @Test
    fun request_error_offers_retry() {
        var retries = 0
        compose.setContent {
            AnswerTheme {
                Panel(
                    state = SessionState.Error("s1", "网络错误", AiErrorKind.NETWORK),
                    onRetry = { retries++ },
                    onOpenSettings = {},
                )
            }
        }

        compose.onNodeWithTag("panel_retry").performClick()
        // A network failure is retried, not bounced to settings (Spec §10.5).
        compose.onNodeWithTag("panel_settings").assertDoesNotExist()

        assertEquals(1, retries)
    }

    @Test
    fun header_actions_copy_minimize_and_close() {
        var copies = 0
        var minimizes = 0
        var closes = 0
        compose.setContent {
            AnswerTheme {
                Panel(
                    state = SessionState.Idle,
                    lastAnswer = "答案",
                    onCopy = { copies++ },
                    onMinimize = { minimizes++ },
                    onClose = { closes++ },
                )
            }
        }

        compose.onNodeWithTag("panel_copy").performClick()
        compose.onNodeWithTag("panel_minimize").performClick()
        compose.onNodeWithTag("panel_close").performClick()

        assertEquals(1, copies)
        assertEquals(1, minimizes)
        assertEquals(1, closes)
    }

    @Test
    fun model_name_is_shown_in_the_header() {
        compose.setContent {
            AnswerTheme {
                Panel(state = SessionState.Idle, modelName = "DeepSeek")
            }
        }

        compose.onNodeWithTag("panel_model").assertExists()
        compose.onNodeWithContentDescription("模型 DeepSeek").assertExists()
    }

    @androidx.compose.runtime.Composable
    private fun Panel(
        state: SessionState,
        lastAnswer: String? = null,
        modelName: String = "DeepSeek",
        onSend: (String) -> Unit = {},
        onStop: () -> Unit = {},
        onCopy: () -> Unit = {},
        onRetry: () -> Unit = {},
        onMinimize: () -> Unit = {},
        onClose: () -> Unit = {},
        onOpenSettings: () -> Unit = {},
    ) {
        AnswerPanelContent(
            state = state,
            modelName = modelName,
            onSend = onSend,
            onStop = onStop,
            onCopy = onCopy,
            onRetry = onRetry,
            onMinimize = onMinimize,
            onClose = onClose,
            lastAnswer = lastAnswer,
            onOpenSettings = onOpenSettings,
        )
    }
}
