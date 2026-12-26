package com.jacob.answerassistant.ui.settings

import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jacob.answerassistant.MainActivity
import com.jacob.answerassistant.data.settings.SettingsWriter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the real settings store and overlay without capturing a screen or asking a model. */
@RunWith(AndroidJUnit4::class)
class SettingsModeSyncTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun switch_and_overlay_sync_both_ways_without_changing_the_subtitle() {
        val activity = compose.activity
        assumeTrue("Overlay permission required", Settings.canDrawOverlays(activity))
        val source = activity.settingsSource
        val writer = source as SettingsWriter
        val initial = runBlocking { source.settings.first().quickMode }
        val controller = activity.overlayController
        val toggle = compose.onNodeWithTag(SETTINGS_QUICK_MODE_TAG)
        val subtitle = compose.onNodeWithText("减少思考耗时，适合选择与填空")
        val chip = compose.onNodeWithTag("panel_mode")
        fun assertMode(quick: Boolean) {
            runBlocking { withTimeout(5_000L) { source.settings.first { it.quickMode == quick } } }
            val expected = if (quick) "快速模式" else "思考模式"
            compose.waitUntil(5_000L) {
                runCatching { chip.assertTextContains(expected) }.isSuccess
            }
            if (quick) toggle.assertIsOn() else toggle.assertIsOff()
            chip.assertIsDisplayed().assertTextContains(expected)
            subtitle.assertIsDisplayed()
        }

        compose.onNodeWithTag("tab_settings").performClick()
        toggle.performScrollTo()
        val initialBounds = subtitle.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        try {
            // Opening the error variant avoids spending the one-time overlay drag hint.
            compose.runOnIdle { controller.showError("模式联动验证") }
            assertMode(initial)
            // The panel covers the switch, so dispatch the switch's own accessibility action.
            toggle.performSemanticsAction(SemanticsActions.OnClick)
            assertMode(!initial)
            assertEquals(initialBounds, subtitle.fetchSemanticsNode().boundsInRoot)
            chip.performTouchInput { click() }
            assertMode(initial)
            assertEquals(initialBounds, subtitle.fetchSemanticsNode().boundsInRoot)
        } finally {
            compose.runOnUiThread { controller.removeAll() }
            runBlocking {
                if (source.settings.first().quickMode != initial) writer.setQuickMode(initial)
                assertEquals(initial, source.settings.first().quickMode)
            }
        }
    }
}
