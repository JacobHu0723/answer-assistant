package com.jacob.answerassistant.ui.launch

import android.app.Activity
import android.content.Intent
import android.os.Build
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jacob.answerassistant.R
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.di.SdkInt
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.permission.CaptureServiceStarter
import com.jacob.answerassistant.permission.PermissionChecker
import com.jacob.answerassistant.permission.PermissionStatus
import com.jacob.answerassistant.permission.PermissionStatusProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** One-shot requests the launch screen needs the Activity to perform (R42). */
sealed interface LaunchEvent {

    /** Overlay permission is missing; open the system overlay settings screen. */
    data object RequestOverlayPermission : LaunchEvent

    /** Overlay permission is held; ask for MediaProjection consent. */
    data object RequestMediaProjection : LaunchEvent

    /** The user asked to leave the launch flow for the settings tab. */
    data object OpenSettings : LaunchEvent
}

/** Inline launch errors; the launch screen resolves each to its string resource. */
enum class LaunchError(@StringRes val messageRes: Int) {
    /** The MediaProjection consent dialog was dismissed. */
    CapturePermissionDenied(R.string.launch_error_capture_denied),

    /** Back from overlay settings without granting the permission. */
    OverlayPermissionRequired(R.string.launch_error_overlay_required),

    /** The overlay permission was revoked mid-session; capture was stopped. */
    OverlayPermissionRevoked(R.string.launch_error_overlay_revoked),

    /** The platform rejected the foreground-service start. */
    CaptureStartFailed(R.string.launch_error_capture_start_failed),
}

/**
 * Owns the launch screen's permission flow: which permission to request, starting and
 * stopping the capture service, showing or removing the overlay, and the inline error shown
 * when a permission is denied (R42).
 *
 * [isCapturing] mirrors [CaptureSessionHolder.running] for the ViewModel's lifetime, so a
 * service that stops itself (revoked sharing, null projection) cannot leave the launch screen
 * disabled or a dead pill on screen.
 */
@HiltViewModel
class LaunchImportViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val serviceStarter: CaptureServiceStarter,
    private val overlayController: OverlayController,
    private val permissionStatusProvider: PermissionStatusProvider,
    captureSessionHolder: CaptureSessionHolder,
    @SdkInt private val sdkInt: Int,
) : ViewModel() {

    private val _isCapturing = MutableStateFlow(captureSessionHolder.running.value)
    val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    /** Whether the Android 15 whole-screen guidance dialog should be shown before consent. */
    private val _showFullScreenHint = MutableStateFlow(false)
    val showFullScreenHint: StateFlow<Boolean> = _showFullScreenHint.asStateFlow()

    /** Android 15's chooser defaults to one app; the hint has been read once per ViewModel. */
    private var fullScreenHintAcknowledged = false

    /** The permission strip on the launch screen; refreshed whenever the screen resumes (I10). */
    private val _permissionStatus = MutableStateFlow(permissionStatusProvider.status())
    val permissionStatus: StateFlow<PermissionStatus> = _permissionStatus.asStateFlow()

    private val _events = MutableSharedFlow<LaunchEvent>(extraBufferCapacity = EVENTS_BUFFER)
    val events: SharedFlow<LaunchEvent> = _events.asSharedFlow()

    private val _error = MutableStateFlow<LaunchError?>(null)
    val error: StateFlow<LaunchError?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            overlayController.overlayPermissionLost.collect { lost ->
                if (lost) _error.value = LaunchError.OverlayPermissionRevoked
            }
        }
        viewModelScope.launch {
            var wasRunning = captureSessionHolder.running.value
            captureSessionHolder.running.collect { running ->
                _isCapturing.value = running
                when {
                    running -> overlayController.showControlPill()
                    // A transition to stopped means the service ended (user revoked sharing or
                    // the projection failed): never leave a dead pill or panel behind.
                    wasRunning -> overlayController.removeAll()
                }
                wasRunning = running
            }
        }
    }

    /** Start button: request overlay permission first, then MediaProjection consent. */
    fun onCapturePressed() {
        if (_isCapturing.value) return
        _error.value = null
        overlayController.acknowledgeOverlayPermissionLost()
        if (!permissionChecker.canDrawOverlays()) {
            _events.tryEmit(LaunchEvent.RequestOverlayPermission)
        } else {
            requestProjection()
        }
    }

    /**
     * Result of the overlay-settings screen (including Back). A still-missing permission is
     * reported inline and never relaunches settings: only the explicit retry does that, so the
     * user cannot be trapped in a settings loop.
     */
    fun onOverlayPermissionResult() {
        if (permissionChecker.canDrawOverlays()) {
            _error.value = null
            overlayController.acknowledgeOverlayPermissionLost()
            requestProjection()
        } else {
            _error.value = LaunchError.OverlayPermissionRequired
        }
    }

    /**
     * On Android 15 the MediaProjection chooser defaults to a single app, which stops the capture
     * as soon as the user switches apps. Explain the whole-screen choice once before the system
     * dialog; every other platform goes straight to consent.
     */
    private fun requestProjection() {
        val needsFullScreenHint = sdkInt >= Build.VERSION_CODES.VANILLA_ICE_CREAM &&
            !fullScreenHintAcknowledged
        if (needsFullScreenHint) {
            _showFullScreenHint.value = true
        } else {
            _events.tryEmit(LaunchEvent.RequestMediaProjection)
        }
    }

    /** The whole-screen hint was read: remember it and continue to the system consent dialog. */
    fun confirmFullScreenHint() {
        fullScreenHintAcknowledged = true
        _showFullScreenHint.value = false
        _error.value = null
        _events.tryEmit(LaunchEvent.RequestMediaProjection)
    }

    /** The whole-screen hint was dismissed: no capture and no error, the user can decide later. */
    fun dismissFullScreenHint() {
        _showFullScreenHint.value = false
    }

    /** Result of the MediaProjection consent dialog: start the service or report denial. */
    fun onCapturePermissionGranted(resultCode: Int, data: Intent) {
        if (resultCode != Activity.RESULT_OK) {
            _error.value = LaunchError.CapturePermissionDenied
            return
        }
        _error.value = null
        if (!serviceStarter.start(resultCode, data)) {
            _error.value = LaunchError.CaptureStartFailed
        }
        // On a successful start the running observer shows the pill once the service publishes
        // the projection; a service that never starts therefore never leaves a pill behind.
    }

    /** Exit: stop the capture service and remove both overlay windows. */
    fun onExitPressed() {
        serviceStarter.stop()
        overlayController.removeAll()
        _isCapturing.value = false
        _error.value = null
    }

    /** Re-reads the three system grants after returning from a permission page (I10). */
    fun refreshPermissions() {
        _permissionStatus.value = permissionStatusProvider.status()
    }

    private companion object {
        const val EVENTS_BUFFER = 16
    }
}
