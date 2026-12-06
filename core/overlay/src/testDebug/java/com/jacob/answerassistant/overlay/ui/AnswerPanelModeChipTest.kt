package com.jacob.answerassistant.overlay.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.session.SessionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The `.overlay-mode` chip is the 快速模式 switch (prototype `#overlayMode`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w393dp-h873dp-xxhdpi")
class AnswerPanelModeChipTest {

    @get:Rule
    val compose = createComposeRule()

    private fun setPanel(
        quickMode: Boolean,
        onToggle: () -> Unit = {},
        onBounds: (Rect?) -> Unit = {},
    ) {
        compose.setContent {
            AnswerTheme {
                AnswerPanelContent(
                    state = SessionState.Idle,
                    onSend = {},
                    onStop = {},
                    onCapture = {},
                    onRetry = {},
                    onClose = {},
                    quickMode = quickMode,
                    onToggleQuickMode = onToggle,
                    onModeChipBoundsChanged = onBounds,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun the_chip_is_a_button_that_reports_every_tap() {
        var taps = 0
        setPanel(quickMode = true, onToggle = { taps++ })

        compose.onNodeWithTag("panel_mode").performClick()
        compose.onNodeWithTag("panel_mode").performClick()

        assertEquals("each tap must ask for one toggle", 2, taps)
    }

    @Test
    fun the_chip_state_is_the_thinking_mode() {
        // aria-pressed is `!quickMode` in the prototype. One setContent per test, so the mode
        // flips through state instead of a second composition.
        var quick by mutableStateOf(true)
        compose.setContent {
            AnswerTheme {
                AnswerPanelContent(
                    state = SessionState.Idle,
                    onSend = {},
                    onStop = {},
                    onCapture = {},
                    onRetry = {},
                    onClose = {},
                    quickMode = quick,
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("panel_mode").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off),
        )

        quick = false
        compose.waitForIdle()

        compose.onNodeWithTag("panel_mode").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On),
        )
        compose.onNodeWithText("思考模式").assertIsDisplayed()
    }

    @Test
    fun the_chip_names_the_mode_it_switches_to() {
        // The prototype sets aria-label to the action, not the state: a screen reader must hear
        // "切换思考模式" while the chip shows 快速模式, otherwise the visible text and the
        // toggleable state read as a contradiction ("快速模式, 关闭").
        var quick by mutableStateOf(true)
        compose.setContent {
            AnswerTheme {
                AnswerPanelContent(
                    state = SessionState.Idle,
                    onSend = {},
                    onStop = {},
                    onCapture = {},
                    onRetry = {},
                    onClose = {},
                    quickMode = quick,
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("panel_mode").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf("切换思考模式"),
            ),
        )

        quick = false
        compose.waitForIdle()

        compose.onNodeWithTag("panel_mode").assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf("切换快速模式"),
            ),
        )
    }

    @Test
    fun the_chip_reports_its_bounds_inside_the_header() {
        var bounds: Rect? = null
        setPanel(quickMode = true, onBounds = { bounds = it })

        val reported = bounds
        assertNotNull("the chip must report its bounds", reported)
        assertTrue("the chip must have a size", requireNotNull(reported).width > 0f)
        // The header drag band is 64dp measured from the top of the panel content. Robolectric's
        // test activity offsets the whole composition by the system bars, so the chip's top is
        // compared against the composition root's top, which is the window top in the real window.
        val rootTop = compose.onRoot().fetchSemanticsNode().boundsInWindow.top
        val density = ApplicationProvider
            .getApplicationContext<Context>()
            .resources.displayMetrics.density
        val headerPx = 64f * density
        assertTrue(
            "the chip top ${reported.top - rootTop} must sit inside the 64dp header",
            reported.top - rootTop < headerPx,
        )
    }
}
