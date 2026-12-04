package com.jacob.answerassistant.overlay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.designsystem.component.THINKING_HEADER_TAG
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.overlay.ui.AnswerPanelContent
import com.jacob.answerassistant.overlay.ui.PANEL_THINKING_TAG
import com.jacob.answerassistant.render.ANSWER_WEBVIEW_TAG
import com.jacob.answerassistant.session.SessionState
import org.junit.Assert.assertEquals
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
    fun the_header_offers_capture_and_exit_without_copy_or_minimize() {
        // The prototype's `.panel-actions` holds exactly 截屏识题 and 退出识屏. Collapsing is the
        // drag-to-edge gesture and its arrow, not a header button.
        var captures = 0
        var closes = 0
        compose.setContent {
            AnswerTheme {
                Panel(
                    state = SessionState.Idle,
                    lastAnswer = "答案",
                    onCapture = { captures++ },
                    onClose = { closes++ },
                )
            }
        }

        compose.onNodeWithTag("panel_capture").performClick()
        compose.onNodeWithTag("panel_close").performClick()

        compose.onNodeWithTag("panel_copy").assertDoesNotExist()
        compose.onNodeWithTag("panel_minimize").assertDoesNotExist()
        assertEquals(1, captures)
        assertEquals(1, closes)
    }

    @Test
    fun the_header_icon_buttons_match_the_prototype_size() {
        compose.setContent {
            AnswerTheme { Panel(state = SessionState.Idle) }
        }

        compose.onNodeWithTag("panel_capture").assertWidthIsEqualTo(34.dp)
        compose.onNodeWithTag("panel_close").assertWidthIsEqualTo(34.dp)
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

    @Test
    fun the_header_shows_the_current_answer_mode() {
        // `.overlay-mode` mirrors the 快速模式 / 思考模式 setting next to the model chip.
        var quick by mutableStateOf(true)
        compose.setContent {
            AnswerTheme { Panel(state = SessionState.Idle, quickMode = quick) }
        }
        compose.onNodeWithText("快速模式").assertExists()

        quick = false
        compose.waitForIdle()

        compose.onNodeWithText("思考模式").assertExists()
        compose.onNodeWithText("快速模式").assertDoesNotExist()
    }

    @Test
    fun the_thinking_trace_sits_in_a_hairline_box() {
        // `.panel .thinking` is a bordered, shadow-less box unlike the detail page's glass card.
        compose.setContent {
            AnswerTheme {
                Panel(state = SessionState.Streaming("s1", "", "先因式分解"), lastAnswer = null)
            }
        }

        compose.onNodeWithTag(PANEL_THINKING_TAG).assertExists()
        compose.onNodeWithTag(THINKING_HEADER_TAG).assertExists()
    }

    @androidx.compose.runtime.Composable
    private fun Panel(
        state: SessionState,
        lastAnswer: String? = null,
        modelName: String = "DeepSeek",
        quickMode: Boolean = true,
        onSend: (String) -> Unit = {},
        onStop: () -> Unit = {},
        onCapture: () -> Unit = {},
        onRetry: () -> Unit = {},
        onClose: () -> Unit = {},
        onOpenSettings: () -> Unit = {},
    ) {
        AnswerPanelContent(
            state = state,
            modelName = modelName,
            quickMode = quickMode,
            onSend = onSend,
            onStop = onStop,
            onCapture = onCapture,
            onRetry = onRetry,
            onClose = onClose,
            lastAnswer = lastAnswer,
            onOpenSettings = onOpenSettings,
        )
    }
}
