package com.jacob.answerassistant.overlay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.session.SessionState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * JVM-level checks for the panel dismissal contract (Spec §12.5). The animated path needs a real
 * window and is covered by the deferred device pass; here we lock down the immediate paths and
 * the flash channel that do not need one.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnswerPanelDismissTest {

    private fun newWindow(): AnswerPanelWindow = AnswerPanelWindow(
        ApplicationProvider.getApplicationContext<Context>(),
        AnswerPanelWindow.Callbacks(),
    )

    @Test
    fun dismiss_before_the_window_is_attached_calls_back_immediately() {
        val window = newWindow()
        var dismissed = 0

        window.dismiss { dismissed += 1 }

        assertThat(dismissed).isEqualTo(1)
        assertThat(window.isAttached).isFalse()
    }

    @Test
    fun dismiss_after_remove_still_calls_back_immediately() {
        val window = newWindow()
        window.remove()
        var dismissed = false

        window.dismiss { dismissed = true }

        assertThat(dismissed).isTrue()
        assertThat(window.isAttached).isFalse()
    }

    @Test
    fun remove_is_idempotent() {
        val window = newWindow()

        window.remove()
        window.remove()

        assertThat(window.isAttached).isFalse()
        assertThat(window.isMinimized).isFalse()
        assertThat(window.isHiddenForCapture).isFalse()
    }

    @Test
    fun flash_token_bumps_per_capture_and_survives_renders() {
        val window = newWindow()

        assertThat(window.currentFlashToken).isEqualTo(0)
        window.flashEdgeHighlight()
        window.flashEdgeHighlight()
        assertThat(window.currentFlashToken).isEqualTo(2)

        // A plain render (session/answer update) must not swallow a pending highlight.
        window.render(PanelUiState(session = SessionState.Idle, lastAnswer = "答案"))
        assertThat(window.currentFlashToken).isEqualTo(2)
    }
}
