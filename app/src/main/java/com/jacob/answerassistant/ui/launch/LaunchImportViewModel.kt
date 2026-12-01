package com.jacob.answerassistant.ui.launch

import android.app.Activity
import android.content.Intent
import androidx.lifecycle.ViewModel
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.permission.CaptureServiceStarter
import com.jacob.answerassistant.permission.PermissionChecker
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** One-shot requests the launch screen needs the Activity to perform (R42). */
sealed interface LaunchEvent {

    /** Overlay permission is missing; open the system overlay settings screen. */
    data object RequestOverlayPermission : LaunchEvent

    /** Overlay permission is held; ask for MediaProjection consent. */
    data object RequestMediaProjection : LaunchEvent

    /** The projection was granted and the capture service was started. */
    data class StartService(val resultCode: Int, val data: Intent) : LaunchEvent

    /** The user asked to leave the launch flow for the settings tab. */
    data object OpenSettings : LaunchEvent
}

/**
 * Owns the launch screen's permission flow: which permission to request, starting and
 * stopping the capture service, showing or removing the overlay, and the inline error shown
 * when the user denies screen capture (R42).
 */
@HiltViewModel
class LaunchImportViewModel @Inject constructor(
    private val permissionChecker: PermissionChecker,
    private val serviceStarter: CaptureServiceStarter,
    private val overlayController: OverlayController,
    captureSessionHolder: CaptureSessionHolder,
) : ViewModel() {

    private val _isCapturing = MutableStateFlow(captureSessionHolder.running.value)
    val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    private val _events = MutableSharedFlow<LaunchEvent>(extraBufferCapacity = EVENTS_BUFFER)
    val events: SharedFlow<LaunchEvent> = _events.asSharedFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Start button: request overlay permission first, then MediaProjection consent. */
    fun onCapturePressed() {
        if (_isCapturing.value) return
        _error.value = null
        if (!permissionChecker.canDrawOverlays()) {
            _events.tryEmit(LaunchEvent.RequestOverlayPermission)
        } else {
            _events.tryEmit(LaunchEvent.RequestMediaProjection)
        }
    }

    /** Result of the MediaProjection consent dialog: start the service or report denial. */
    fun onCapturePermissionGranted(resultCode: Int, data: Intent) {
        if (resultCode == Activity.RESULT_OK) {
            _error.value = null
            serviceStarter.start(resultCode, data)
            _isCapturing.value = true
            overlayController.showControlPill()
            _events.tryEmit(LaunchEvent.StartService(resultCode, data))
        } else {
            _error.value = CAPTURE_PERMISSION_DENIED
        }
    }

    /** Exit: stop the capture service and remove both overlay windows. */
    fun onExitPressed() {
        serviceStarter.stop()
        overlayController.removeAll()
        _isCapturing.value = false
        _error.value = null
    }

    companion object {
        /** Inline error shown when the MediaProjection dialog is dismissed. */
        const val CAPTURE_PERMISSION_DENIED = "未获得录屏权限，无法开始识屏"

        private const val EVENTS_BUFFER = 16
    }
}
