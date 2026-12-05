package com.jacob.answerassistant.overlay.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.junit4.createComposeRule
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.session.SessionState
import org.junit.Assert.assertEquals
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

    /** Records what the panel asks the focus system to do, so no real field has to be focused. */
    private class RecordingFocusManager : FocusManager {
        var clearCalls = 0

        override fun clearFocus(force: Boolean) {
            clearCalls++
        }

        override fun moveFocus(direction: FocusDirection): Boolean = false
    }
}
