package com.jacob.answerassistant.ui.launch

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjection
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.permission.CaptureServiceStarter
import com.jacob.answerassistant.permission.PermissionChecker
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionStatusProvider
import com.jacob.answerassistant.permission.PermissionTarget
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Behavior of the launch screen's permission flow: which permission to request, service start and
 * reconciliation, overlay show/remove, and the inline errors for each denial path.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LaunchImportViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    class MainDispatcherRule(
        private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
    ) : TestWatcher() {
        override fun starting(description: Description) {
            Dispatchers.setMain(dispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    private class FakePermissionChecker(
        var overlayGranted: Boolean = true,
        var notificationGranted: Boolean = true,
    ) : PermissionChecker {
        override fun canDrawOverlays(): Boolean = overlayGranted

        override fun hasNotificationPermission(): Boolean = notificationGranted

        override fun overlaySettingsIntent(): Intent = Intent("test.OVERLAY_SETTINGS")
    }

    private class FakeServiceStarter : CaptureServiceStarter {
        var startResult = true
        var startCalls = 0
        var stopCalls = 0
        var lastResultCode: Int? = null
        var lastData: Intent? = null

        override fun start(resultCode: Int, data: Intent): Boolean {
            startCalls++
            lastResultCode = resultCode
            lastData = data
            return startResult
        }

        override fun stop() {
            stopCalls++
        }
    }

    private val permissionChecker = FakePermissionChecker()
    private val serviceStarter = FakeServiceStarter()
    private val overlay = mockk<OverlayController>(relaxed = true)
    private val overlayPermissionLost = MutableStateFlow(false)

    init {
        every { overlay.overlayPermissionLost } returns overlayPermissionLost
        every { overlay.acknowledgeOverlayPermissionLost() } answers {
            overlayPermissionLost.value = false
        }
    }

    private val captureSessionHolder = CaptureSessionHolder()
    private val projection: MediaProjection = mockk(relaxed = true)
    private val permissionStatusProvider = FakePermissionStatusProvider()

    private fun newViewModel(sdkInt: Int = 35): LaunchImportViewModel = LaunchImportViewModel(
        permissionChecker = permissionChecker,
        serviceStarter = serviceStarter,
        overlayController = overlay,
        permissionStatusProvider = permissionStatusProvider,
        captureSessionHolder = captureSessionHolder,
        sdkInt = sdkInt,
    )

    /** Simulates the service obtaining the projection after a successful start. */
    private fun serviceRunning() {
        captureSessionHolder.start(projection)
    }

    /** Subscribes before the action so the replay-free SharedFlow deliveries are observed. */
    private fun TestScope.collectEvents(vm: LaunchImportViewModel): List<LaunchEvent> {
        val events = mutableListOf<LaunchEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.events.collect { events += it }
        }
        return events
    }

    @Test
    fun granted_permission_starts_service_and_shows_pill_when_running() = runTest {
        val vm = newViewModel()

        vm.onCapturePermissionGranted(Activity.RESULT_OK, Intent())

        assertThat(serviceStarter.startCalls).isEqualTo(1)
        assertThat(serviceStarter.lastResultCode).isEqualTo(Activity.RESULT_OK)
        assertThat(vm.isCapturing.value).isFalse()
        verify(exactly = 0) { overlay.showControlPill() }

        serviceRunning()

        assertThat(vm.isCapturing.value).isTrue()
        verify { overlay.showControlPill() }
    }

    @Test
    fun denied_permission_sets_error_and_does_not_start() = runTest {
        val vm = newViewModel()

        vm.onCapturePermissionGranted(Activity.RESULT_CANCELED, Intent())

        assertThat(serviceStarter.startCalls).isEqualTo(0)
        assertThat(vm.isCapturing.value).isFalse()
        assertThat(vm.error.value).isEqualTo(LaunchError.CapturePermissionDenied)
        verify(exactly = 0) { overlay.showControlPill() }
    }

    @Test
    fun overlay_denial_result_sets_error_without_relaunching_settings() = runTest {
        permissionChecker.overlayGranted = false
        val vm = newViewModel()
        val events = collectEvents(vm)

        vm.onOverlayPermissionResult()
        runCurrent()

        assertThat(vm.error.value).isEqualTo(LaunchError.OverlayPermissionRequired)
        assertThat(events).isEmpty()
    }

    @Test
    fun retry_after_overlay_denial_requests_overlay_settings_again() = runTest {
        permissionChecker.overlayGranted = false
        val vm = newViewModel()
        val events = collectEvents(vm)

        vm.onOverlayPermissionResult()
        vm.onCapturePressed()
        runCurrent()

        assertThat(events).containsExactly(LaunchEvent.RequestOverlayPermission)
    }

    @Test
    fun overlay_granted_result_requests_media_projection() = runTest {
        // Below Android 15 there is no whole-screen hint, so the consent request is direct.
        val vm = newViewModel(sdkInt = 34)
        val events = collectEvents(vm)

        vm.onOverlayPermissionResult()
        runCurrent()

        assertThat(vm.error.value).isNull()
        assertThat(events).containsExactly(LaunchEvent.RequestMediaProjection)
    }

    @Test
    fun start_failure_sets_error_and_leaves_no_pill() = runTest {
        serviceStarter.startResult = false
        val vm = newViewModel()

        vm.onCapturePermissionGranted(Activity.RESULT_OK, Intent())

        assertThat(vm.error.value).isEqualTo(LaunchError.CaptureStartFailed)
        assertThat(vm.isCapturing.value).isFalse()
        verify(exactly = 0) { overlay.showControlPill() }
    }

    @Test
    fun service_stop_clears_capturing_and_removes_overlays() = runTest {
        val vm = newViewModel()
        vm.onCapturePermissionGranted(Activity.RESULT_OK, Intent())
        serviceRunning()
        assertThat(vm.isCapturing.value).isTrue()

        captureSessionHolder.clear()

        assertThat(vm.isCapturing.value).isFalse()
        verify { overlay.removeAll() }
    }

    @Test
    fun exit_stops_service_and_removes_overlay() = runTest {
        val vm = newViewModel()
        vm.onCapturePermissionGranted(Activity.RESULT_OK, Intent())
        serviceRunning()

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
        // Below Android 15 the consent request is direct: no whole-screen hint first.
        val vm = newViewModel(sdkInt = 34)
        val events = collectEvents(vm)

        vm.onCapturePressed()
        runCurrent()

        assertThat(events).containsExactly(LaunchEvent.RequestMediaProjection)
        assertThat(serviceStarter.startCalls).isEqualTo(0)
    }

    @Test
    fun android_15_capture_shows_the_full_screen_hint_without_requesting_consent() = runTest {
        val vm = newViewModel(sdkInt = 35)
        val events = collectEvents(vm)

        vm.onCapturePressed()
        runCurrent()

        assertThat(vm.showFullScreenHint.value).isTrue()
        assertThat(events).isEmpty()
        assertThat(serviceStarter.startCalls).isEqualTo(0)
    }

    @Test
    fun confirming_the_hint_hides_it_and_requests_consent_once() = runTest {
        val vm = newViewModel(sdkInt = 35)
        val events = collectEvents(vm)
        vm.onCapturePressed()
        runCurrent()

        vm.confirmFullScreenHint()
        runCurrent()

        assertThat(vm.showFullScreenHint.value).isFalse()
        assertThat(events).containsExactly(LaunchEvent.RequestMediaProjection)
    }

    @Test
    fun dismissing_the_hint_neither_requests_consent_nor_shows_an_error() = runTest {
        val vm = newViewModel(sdkInt = 35)
        val events = collectEvents(vm)
        vm.onCapturePressed()
        runCurrent()

        vm.dismissFullScreenHint()
        runCurrent()

        assertThat(vm.showFullScreenHint.value).isFalse()
        assertThat(vm.error.value).isNull()
        assertThat(events).isEmpty()
    }

    @Test
    fun a_capture_after_acknowledging_the_hint_requests_consent_directly() = runTest {
        val vm = newViewModel(sdkInt = 35)
        val events = collectEvents(vm)
        vm.onCapturePressed()
        vm.confirmFullScreenHint()
        runCurrent()

        vm.onCapturePressed()
        runCurrent()

        assertThat(vm.showFullScreenHint.value).isFalse()
        assertThat(events).containsExactly(
            LaunchEvent.RequestMediaProjection,
            LaunchEvent.RequestMediaProjection,
        )
    }

    @Test
    fun below_android_15_capture_requests_consent_directly() = runTest {
        val vm = newViewModel(sdkInt = 34)
        val events = collectEvents(vm)

        vm.onCapturePressed()
        runCurrent()

        assertThat(vm.showFullScreenHint.value).isFalse()
        assertThat(events).containsExactly(LaunchEvent.RequestMediaProjection)
    }

    @Test
    fun android_15_overlay_grant_shows_the_hint_only_once() = runTest {
        val vm = newViewModel(sdkInt = 35)
        val events = collectEvents(vm)

        vm.onOverlayPermissionResult()
        runCurrent()
        assertThat(vm.showFullScreenHint.value).isTrue()
        assertThat(events).isEmpty()

        vm.confirmFullScreenHint()
        runCurrent()
        assertThat(events).containsExactly(LaunchEvent.RequestMediaProjection)

        vm.onOverlayPermissionResult()
        runCurrent()
        assertThat(vm.showFullScreenHint.value).isFalse()
        assertThat(events).containsExactly(
            LaunchEvent.RequestMediaProjection,
            LaunchEvent.RequestMediaProjection,
        )
    }

    @Test
    fun permission_strip_starts_from_the_current_grants() = runTest {
        permissionStatusProvider.current = PermissionStatus(
            overlayGranted = false,
            notificationsEnabled = true,
            batteryOptimizationIgnored = false,
        )

        val vm = newViewModel()

        assertThat(vm.permissionStatus.value.overlayGranted).isFalse()
        assertThat(vm.permissionStatus.value.notificationsEnabled).isTrue()
        assertThat(vm.permissionStatus.value.batteryOptimizationIgnored).isFalse()
    }

    @Test
    fun refreshing_permissions_picks_up_a_new_grant() = runTest {
        permissionStatusProvider.current = PermissionStatus(
            overlayGranted = false,
            notificationsEnabled = false,
            batteryOptimizationIgnored = false,
        )
        val vm = newViewModel()

        permissionStatusProvider.current = PermissionStatus(
            overlayGranted = true,
            notificationsEnabled = true,
            batteryOptimizationIgnored = true,
        )
        vm.refreshPermissions()

        assertThat(vm.permissionStatus.value.overlayGranted).isTrue()
        assertThat(vm.permissionStatus.value.notificationsEnabled).isTrue()
        assertThat(vm.permissionStatus.value.batteryOptimizationIgnored).isTrue()
    }

    @Test
    fun overlay_permission_revocation_is_reported_and_acknowledged_on_retry() = runTest {
        val vm = newViewModel()

        overlayPermissionLost.value = true
        runCurrent()

        assertThat(vm.error.value).isEqualTo(LaunchError.OverlayPermissionRevoked)

        vm.onCapturePressed()

        assertThat(vm.error.value).isNull()
        assertThat(overlayPermissionLost.value).isFalse()
    }

    private class FakePermissionStatusProvider(
        var current: PermissionStatus = PermissionStatus(
            overlayGranted = true,
            notificationsEnabled = true,
            batteryOptimizationIgnored = true,
        ),
    ) : PermissionStatusProvider {
        override fun status(): PermissionStatus = current

        override fun openSettings(target: PermissionTarget) = Unit
    }

}
