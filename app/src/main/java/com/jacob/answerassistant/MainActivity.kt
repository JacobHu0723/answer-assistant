package com.jacob.answerassistant

import android.Manifest
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.jacob.answerassistant.capture.CaptureController
import com.jacob.answerassistant.capture.CaptureResult
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.data.settings.SettingsSource
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.permission.PermissionChecker
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.ui.AnswerApp
import com.jacob.answerassistant.ui.launch.LaunchEvent
import com.jacob.answerassistant.ui.launch.LaunchImportViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * Owns the permission flow, the capture service lifecycle and the overlay actions (R38).
 *
 * Permission order: start button → overlay settings when missing → notification permission
 * (API 33+) → MediaProjection consent → foreground service → floating pill. The overlay's
 * capture action is wired here, because only the Activity can run the suspend capture call on
 * its lifecycle and marshal the result back to the main thread (R41).
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var overlayController: OverlayController

    @Inject
    lateinit var captureController: CaptureController

    @Inject
    lateinit var sessionManager: SessionManager

    @Inject
    lateinit var captureSessionHolder: CaptureSessionHolder

    @Inject
    lateinit var permissionChecker: PermissionChecker

    @Inject
    lateinit var settingsSource: SettingsSource

    private val viewModel: LaunchImportViewModel by viewModels()

    /** Route requested through the `route` intent extra, consumed by the NavHost. */
    private var pendingRoute: String? by mutableStateOf(null)

    private val overlaySettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        // Back from overlay settings: report the result inline instead of relaunching settings,
        // so pressing Back cannot bounce the user into a loop (Important 1).
        viewModel.onOverlayPermissionResult()
    }

    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        // Notifications are optional for capture; continue either way.
        requestProjectionConsent()
    }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            viewModel.onCapturePermissionGranted(result.resultCode, data)
        } else {
            viewModel.onCapturePermissionGranted(RESULT_CANCELED, Intent())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The mesh background runs under the gesture bar; without this the platform paints a
        // white contrast scrim behind the pill (小白条没有沉浸).
        applyImmersiveNavigationBar(window)

        overlayController.setActions(
            onCapture = ::captureAndAnswer,
            onExit = {
                viewModel.onExitPressed()
                sessionManager.exitAll()
            },
            onOpenSettings = ::openSettings,
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect(::handleEvent)
            }
        }

        // Consume the launch route only on a fresh start. On recreation the Compose state was
        // restored with the route already applied; re-reading the same extra would navigate to
        // settings again after rotation (T16 Minor 17).
        if (savedInstanceState == null) {
            handleRoute(intent)
        }
        setContent {
            AnswerApp(
                viewModel = viewModel,
                settingsSource = settingsSource,
                pendingRoute = pendingRoute,
                onRouteConsumed = { pendingRoute = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRoute(intent)
    }

    override fun onDestroy() {
        // A finishing Activity must not leave a pill whose capture/exit callbacks point at this
        // dead instance (M5). Configuration changes keep the session alive.
        if (isFinishing) {
            viewModel.onExitPressed()
        }
        // The overlay outlives this Activity; never retain its lambdas past destruction.
        overlayController.setActions({}, {}, {})
        super.onDestroy()
    }

    private fun handleEvent(event: LaunchEvent) {
        when (event) {
            LaunchEvent.RequestOverlayPermission ->
                overlaySettingsLauncher.launch(permissionChecker.overlaySettingsIntent())

            LaunchEvent.RequestMediaProjection -> {
                val needsNotification = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !permissionChecker.hasNotificationPermission()
                if (needsNotification) {
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    requestProjectionConsent()
                }
            }

            // The ViewModel already started the service through CaptureServiceStarter.
            LaunchEvent.OpenSettings -> openSettings()
        }
    }

    private fun requestProjectionConsent() {
        val manager = getSystemService(MediaProjectionManager::class.java) ?: return
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun handleRoute(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_ROUTE) == ROUTE_SETTINGS) {
            pendingRoute = ROUTE_SETTINGS
        }
    }

    private fun openSettings() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(EXTRA_ROUTE, ROUTE_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }

    /** Captures one screenshot and starts a new answer session (R41). */
    private fun captureAndAnswer() {
        val projection = captureSessionHolder.projection
        if (projection == null) {
            // A retry that re-reads a null projection would fail again: restart the permission
            // and consent flow instead.
            viewModel.onCapturePressed()
            return
        }
        val (width, height) = screenSize()
        lifecycleScope.launch {
            when (val result = captureController.capture(projection, width, height)) {
                is CaptureResult.Success -> {
                    sessionManager.startCapture(result.bitmap, SOURCE_SCREEN)
                    overlayController.showAnswerPanel()
                }

                CaptureResult.BlackFrame ->
                    overlayController.showError(getString(R.string.capture_error_black_frame))

                is CaptureResult.Failure -> overlayController.showError(result.message)
            }
        }
    }

    /** Real screen size, including system bars (R44). */
    private fun screenSize(): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            return bounds.width() to bounds.height()
        }
        @Suppress("DEPRECATION")
        val metrics = DisplayMetrics().also { windowManager.defaultDisplay.getRealMetrics(it) }
        return metrics.widthPixels to metrics.heightPixels
    }

    companion object {
        const val EXTRA_ROUTE = "route"
        const val ROUTE_SETTINGS = "settings"

        private const val SOURCE_SCREEN = "screen"
    }
}
