package com.jacob.answerassistant.overlay

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.data.onboarding.DragHintSeenStore
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsSource
import com.jacob.answerassistant.session.SessionManager
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The overlay controller follows the app settings for as long as it exists, not only while the
 * answer panel is open.
 *
 * The pill, the drag hint and the edge arrow all paint with the resolved dark flag, and they are
 * on screen while the panel is closed. Tying the settings stream to the panel's lifetime left a
 * pill opened in the light theme still light after the user switched to dark (found on device).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class OverlaySettingsObserverTest {

    private class FakeSettingsSource(initial: AppSettings) : SettingsSource {
        val state = MutableStateFlow(initial)
        override val settings: StateFlow<AppSettings> = state
    }

    private fun newController(
        settings: FakeSettingsSource,
        scope: TestScope,
    ): OverlayController = OverlayController(
        context = ApplicationProvider.getApplicationContext<Context>(),
        sessionManager = mockk<SessionManager>(relaxed = true),
        settingsSource = settings,
        captureSessionHolder = CaptureSessionHolder(),
        scope = scope,
        dragHintSeenStore = object : DragHintSeenStore {
            override fun hasSeenDragHint(): Boolean = true
            override fun markDragHintSeen() = Unit
        },
    )

    @Test
    fun the_dark_flag_follows_settings_with_no_panel_open() {
        val settings = FakeSettingsSource(
            AppSettings(followSystemTheme = false, darkTheme = false),
        )
        val scope = TestScope(StandardTestDispatcher())
        val controller = newController(settings, scope)

        scope.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(controller.darkThemeForTest).isFalse()

        settings.state.value = AppSettings(followSystemTheme = false, darkTheme = true)
        scope.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()

        assertThat(controller.darkThemeForTest).isTrue()
    }

    @Test
    fun the_model_name_and_quick_mode_follow_settings_with_no_panel_open() {
        val settings = FakeSettingsSource(AppSettings(defaultProviderId = "deepseek", quickMode = false))
        val scope = TestScope(StandardTestDispatcher())
        val controller = newController(settings, scope)

        scope.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(controller.modelNameForTest).isEqualTo("DeepSeek")
        assertThat(controller.quickModeForTest).isFalse()

        settings.state.value = AppSettings(defaultProviderId = "deepseek", quickMode = true)
        scope.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()

        assertThat(controller.quickModeForTest).isTrue()
    }
}
