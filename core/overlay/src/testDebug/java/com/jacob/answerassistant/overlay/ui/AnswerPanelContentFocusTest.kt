package com.jacob.answerassistant.overlay.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.junit4.createComposeRule
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.session.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The composer blur contract, measured on the JVM.
 *
 * SDK 33 is deliberate: Robolectric keys its sandbox by SDK level, and two Compose test classes in
 * one sandbox leave the second one's idling resource stuck (`AppNotIdleException`). `DragHintContentTest`
 * owns SDK 34; this class takes its own sandbox.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w393dp-h873dp-xxhdpi")
class AnswerPanelContentFocusTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun bumping_the_clear_focus_token_asks_the_focus_manager_to_clear_focus() {
        val focusManager = RecordingFocusManager()
        var token by mutableIntStateOf(0)
        compose.setContent {
            AnswerTheme {
                CompositionLocalProvider(LocalFocusManager provides focusManager) {
                    AnswerPanelContent(
                        state = SessionState.Idle,
                        onSend = {},
                        onStop = {},
                        onCapture = {},
                        onRetry = {},
                        onClose = {},
                        localError = "截图失败",
                        clearInputFocusToken = token,
                    )
                }
            }
        }
        compose.waitForIdle()
        assertEquals("the first composition must not clear focus", 0, focusManager.clearCalls)

        token = 1
        compose.waitForIdle()
        assertEquals("a bumped token must clear the composer focus", 1, focusManager.clearCalls)

        token = 2
        compose.waitForIdle()
        assertEquals("every bump clears focus exactly once", 2, focusManager.clearCalls)
    }

    @Test
    fun the_content_reports_the_composer_top_and_the_error_row_top() {
        // The window routes touches by these two measurements: the composer's real top replaces
        // the fixed 96dp guess, and the error action row (retry / switch model) must be excluded
        // from both the input band and the selectable body (Spec §2).
        var composerTop = -1f
        var errorTop = -1f
        compose.setContent {
            AnswerTheme {
                AnswerPanelContent(
                    state = SessionState.Error(
                        sessionId = "s1",
                        message = "网络错误",
                        kind = com.jacob.answerassistant.ai.AiErrorKind.NETWORK,
                    ),
                    onSend = {},
                    onStop = {},
                    onCapture = {},
                    onRetry = {},
                    onClose = {},
                    lastAnswer = "答案",
                    onComposerTopChanged = { composerTop = it },
                    onErrorActionsTopChanged = { errorTop = it },
                )
            }
        }
        compose.waitForIdle()

        assertTrue("the composer must report its top", composerTop > 0f)
        assertTrue("the error row must report its top", errorTop > 0f)
        assertTrue(
            "the error row sits above the composer; error=$errorTop composer=$composerTop",
            errorTop < composerTop,
        )
    }

    @Test
    fun the_content_clears_the_error_row_top_when_it_disappears() {
        var errorTop = -1f
        var hasError by mutableStateOf(true)
        compose.setContent {
            AnswerTheme {
                AnswerPanelContent(
                    state = if (hasError) {
                        SessionState.Error(
                            sessionId = "s1",
                            message = "网络错误",
                            kind = com.jacob.answerassistant.ai.AiErrorKind.NETWORK,
                        )
                    } else {
                        SessionState.Idle
                    },
                    onSend = {},
                    onStop = {},
                    onCapture = {},
                    onRetry = {},
                    onClose = {},
                    lastAnswer = "答案",
                    onErrorActionsTopChanged = { errorTop = it },
                )
            }
        }
        compose.waitForIdle()
        assertTrue(errorTop > 0f)

        hasError = false
        compose.waitForIdle()
        assertEquals("a hidden error row must report no top", 0f, errorTop, 0.01f)
    }

    /** Records what the panel asks the focus system to do, so no real field has to be focused. */
    private class RecordingFocusManager : FocusManager {
        var clearCalls = 0

        override fun clearFocus(force: Boolean) {
            clearCalls++
        }

        override fun moveFocus(direction: FocusDirection): Boolean = false
    }
}
