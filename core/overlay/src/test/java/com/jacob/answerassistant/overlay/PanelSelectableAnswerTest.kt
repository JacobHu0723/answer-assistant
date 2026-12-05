package com.jacob.answerassistant.overlay

import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.session.SessionState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelSelectableAnswerTest {

    @Test
    fun an_idle_panel_with_a_retained_answer_is_selectable() {
        assertTrue(panelHasSelectableAnswer(SessionState.Idle, lastAnswer = "答案", localError = null))
    }

    @Test
    fun an_empty_panel_is_not_selectable() {
        assertFalse(panelHasSelectableAnswer(SessionState.Idle, lastAnswer = null, localError = null))
    }

    @Test
    fun a_capture_error_hides_the_answer() {
        assertFalse(
            panelHasSelectableAnswer(SessionState.Idle, lastAnswer = "答案", localError = "截图失败"),
        )
    }

    @Test
    fun a_streaming_answer_stays_selectable_even_with_a_local_error() {
        assertTrue(
            panelHasSelectableAnswer(
                SessionState.Streaming("s1", answer = "答案", reasoning = ""),
                lastAnswer = null,
                localError = "截图失败",
            ),
        )
    }

    @Test
    fun a_configuration_error_is_not_selectable() {
        assertFalse(
            panelHasSelectableAnswer(
                SessionState.Error(sessionId = "", message = "未配置 Key", kind = AiErrorKind.AUTH),
                lastAnswer = "答案",
                localError = null,
            ),
        )
    }

    @Test
    fun a_session_error_that_still_shows_the_answer_is_selectable() {
        assertTrue(
            panelHasSelectableAnswer(
                SessionState.Error(sessionId = "s1", message = "网络中断", kind = AiErrorKind.NETWORK),
                lastAnswer = "答案",
                localError = null,
            ),
        )
    }

    @Test
    fun a_blank_streaming_answer_falls_back_to_the_retained_answer() {
        assertTrue(
            panelHasSelectableAnswer(
                SessionState.Streaming("s1", answer = "", reasoning = "思考中"),
                lastAnswer = "上一轮的答案",
                localError = null,
            ),
        )
    }
}
