package com.jacob.answerassistant.ui.launch

import android.app.Activity
import android.content.Intent
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.permission.CaptureServiceStarter
import com.jacob.answerassistant.permission.PermissionChecker
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Behavior of the launch screen's permission flow: the ViewModel decides which permission to ask
 * for, starts the capture service, shows or removes the overlay, and reports denial inline.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LaunchImportViewModelTest {

    private class FakePermissionChecker(
        var overlayGranted: Boolean = true,
        var notificationGranted: Boolean = true,
    ) : PermissionChecker {
        override fun canDrawOverlays(): Boolean = overlayGranted

        override fun hasNotificationPermission(): Boolean = notificationGranted

        override fun overlaySettingsIntent(): Intent = Intent("test.OVERLAY_SETTINGS")
    }

    private class FakeServiceStarter : CaptureServiceStarter {
        var startCalls = 0
        var stopCalls = 0
        var lastResultCode: Int? = null
        var lastData: Intent? = null

        override fun start(resultCode: Int, data: Intent) {
            startCalls++
            lastResultCode = resultCode
            lastData = data
        }

        override fun stop() {
            stopCalls++
        }
    }

    private val permissionChecker = FakePermissionChecker()
    private val serviceStarter = FakeServiceStarter()
    private val overlay = mockk<OverlayController>(relaxed = true)
    private val captureSessionHolder = CaptureSessionHolder()

    private fun newViewModel(): LaunchImportViewModel = LaunchImportViewModel(
        permissionChecker = permissionChecker,
        serviceStarter = serviceStarter,
        overlayController = overlay,
        captureSessionHolder = captureSessionHolder,
    )

    /** Subscribes before the action so the replay-free SharedFlow deliveries are observed. */
    private fun TestScope.collectEvents(vm: LaunchImportViewModel): List<LaunchEvent> {
        val events = mutableListOf<LaunchEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.events.collect { events += it }
        }
        return events
    }

    @Test
    fun granted_permission_starts_service_and_shows_pill() = runTest {
        val vm = newViewModel()

        vm.onCapturePermissionGranted(Activity.RESULT_OK, Intent())

        assertThat(serviceStarter.startCalls).isEqualTo(1)
        assertThat(serviceStarter.lastResultCode).isEqualTo(Activity.RESULT_OK)
        assertThat(vm.isCapturing.value).isTrue()
        verify { overlay.showControlPill() }
    }

    @Test
    fun denied_permission_sets_error_and_does_not_start() = runTest {
        val vm = newViewModel()

        vm.onCapturePermissionGranted(Activity.RESULT_CANCELED, Intent())

        assertThat(serviceStarter.startCalls).isEqualTo(0)
        assertThat(vm.isCapturing.value).isFalse()
        assertThat(vm.error.value).isNotNull()
        verify(exactly = 0) { overlay.showControlPill() }
    }

    @Test
    fun exit_stops_service_and_removes_overlay() = runTest {
        val vm = newViewModel()
        vm.onCapturePermissionGranted(Activity.RESULT_OK, Intent())

        vm.onExitPressed()

        assertThat(serviceStarter.stopCalls).isEqualTo(1)
        assertThat(vm.isCapturing.value).isFalse()
        verify { overlay.removeAll() }
    }

    @Test
    fun missing_overlay_permission_requests_overlay_settings() = runTest {
        permissionChecker.overlayGranted = false
        val vm = newViewModel()
        val events = collectEvents(vm)

        vm.onCapturePressed()
        runCurrent()

        assertThat(events).containsExactly(LaunchEvent.RequestOverlayPermission)
        assertThat(serviceStarter.startCalls).isEqualTo(0)
    }

    @Test
    fun granted_overlay_permission_requests_media_projection() = runTest {
        val vm = newViewModel()
        val events = collectEvents(vm)

        vm.onCapturePressed()
        runCurrent()

        assertThat(events).containsExactly(LaunchEvent.RequestMediaProjection)
        assertThat(serviceStarter.startCalls).isEqualTo(0)
    }
}
