package com.jacob.answerassistant.overlay

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.session.SessionState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The panel follow-up must target the session whose answer is displayed (R45). A history detail
 * screen can browse another session without repointing the manager, so the manager's current
 * session id is never the primary source.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PanelFollowUpSessionTest {

    @Test
    fun displayed_answer_session_wins_over_the_streaming_state() {
        val target = panelFollowUpSessionId(
            answerSessionId = "session-a",
            state = SessionState.Streaming("session-b", "partial", ""),
        )

        assertThat(target).isEqualTo("session-a")
    }

    @Test
    fun falls_back_to_the_streaming_session_when_no_answer_is_held() {
        val target = panelFollowUpSessionId(
            answerSessionId = null,
            state = SessionState.Streaming("session-b", "partial", ""),
        )

        assertThat(target).isEqualTo("session-b")
    }

    @Test
    fun returns_null_when_the_panel_shows_no_answer() {
        val target = panelFollowUpSessionId(
            answerSessionId = null,
            state = SessionState.Idle,
        )

        assertThat(target).isNull()
    }
}
