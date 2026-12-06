package com.jacob.answerassistant.overlay

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.data.onboarding.DragHintSeenStore
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsSource
import com.jacob.answerassistant.data.settings.SettingsWriter
import com.jacob.answerassistant.session.SessionManager
import io.mockk.mockk
import io.mockk.verify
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

    private class RecordingWriter : SettingsWriter {
        val writes = mutableListOf<Boolean>()
        override suspend fun setQuickMode(enabled: Boolean) {
            writes += enabled
        }
    }

    private fun newController(
        settings: FakeSettingsSource,
        scope: TestScope,
        writer: RecordingWriter = RecordingWriter(),
        sessionManager: SessionManager = mockk(relaxed = true),
    ): OverlayController = OverlayController(
        context = ApplicationProvider.getApplicationContext<Context>(),
        sessionManager = sessionManager,
        settingsSource = settings,
        settingsWriter = writer,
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
    fun the_quick_mode_follows_settings_with_no_panel_open() {
        val settings = FakeSettingsSource(AppSettings(defaultProviderId = "deepseek", quickMode = false))
        val scope = TestScope(StandardTestDispatcher())
        val controller = newController(settings, scope)

        scope.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()
        assertThat(controller.quickModeForTest).isFalse()

        settings.state.value = AppSettings(defaultProviderId = "deepseek", quickMode = true)
        scope.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()

        assertThat(controller.quickModeForTest).isTrue()
    }

    @Test
    fun toggling_from_the_panel_flips_the_mode_and_writes_it() {
        val settings = FakeSettingsSource(AppSettings(defaultProviderId = "deepseek", quickMode = true))
        val writer = RecordingWriter()
        val scope = TestScope(StandardTestDispatcher())
        val controller = newController(settings, scope, writer)
        scope.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()

        controller.toggleQuickModeForTest()
        scope.advanceUntilIdle()

        assertThat(controller.quickModeForTest).isFalse()
        assertThat(writer.writes).containsExactly(false)
    }

    @Test
    fun two_quick_taps_land_back_on_the_original_mode() {
        val settings = FakeSettingsSource(AppSettings(defaultProviderId = "deepseek", quickMode = false))
        val writer = RecordingWriter()
        val scope = TestScope(StandardTestDispatcher())
        val controller = newController(settings, scope, writer)
        scope.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()

        controller.toggleQuickModeForTest()
        controller.toggleQuickModeForTest()
        scope.advanceUntilIdle()

        assertThat(controller.quickModeForTest).isFalse()
        assertThat(writer.writes).containsExactly(true, false).inOrder()
    }

    @Test
    fun tapping_the_mode_chip_never_touches_the_running_stream() {
        val settings = FakeSettingsSource(AppSettings(defaultProviderId = "deepseek", quickMode = true))
        val sessionManager = mockk<SessionManager>(relaxed = true)
        val scope = TestScope(StandardTestDispatcher())
        val controller = newController(settings, scope, RecordingWriter(), sessionManager)
        scope.advanceUntilIdle()
        shadowOf(Looper.getMainLooper()).idle()

        controller.toggleQuickModeForTest()
        scope.advanceUntilIdle()

        verify(exactly = 0) { sessionManager.stop() }
        verify(exactly = 0) { sessionManager.sendFollowUp(any(), any()) }
    }
}
