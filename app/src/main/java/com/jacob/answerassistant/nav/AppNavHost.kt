package com.jacob.answerassistant.nav

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion
import com.jacob.answerassistant.ui.feedback.FeedbackScreen
import com.jacob.answerassistant.ui.feedback.feedbackEnter
import com.jacob.answerassistant.ui.feedback.feedbackExit
import com.jacob.answerassistant.ui.history.HistoryScreen
import com.jacob.answerassistant.ui.history.HistoryViewModel
import com.jacob.answerassistant.ui.history.SessionDetailScreen
import com.jacob.answerassistant.ui.history.SessionDetailViewModel
import com.jacob.answerassistant.ui.launch.AlbumImportAction
import com.jacob.answerassistant.ui.launch.AlbumImportViewModel
import com.jacob.answerassistant.ui.launch.LaunchImportScreen
import com.jacob.answerassistant.ui.launch.CameraScreen
import com.jacob.answerassistant.ui.launch.CameraPermissionDialog
import com.jacob.answerassistant.ui.launch.cameraGranted
import com.jacob.answerassistant.ui.launch.LaunchImportViewModel
import com.jacob.answerassistant.ui.settings.SettingsScreen
import com.jacob.answerassistant.ui.settings.SettingsViewModel

/** NavHost routes (R48). Detail is pushed on top of the current tab's back stack. */
object AppRoutes {
    const val LAUNCH = "launch"
    const val CAMERA = "camera"
    const val FEEDBACK = "feedback"
    const val HISTORY = "history"
    const val SETTINGS = "settings"

    const val SESSION_ARG = "sessionId"
    const val SESSION = "session/{$SESSION_ARG}"

    fun session(sessionId: String): String = "session/${Uri.encode(sessionId)}"
}

/** Switches to a top-level tab, saving and restoring each tab's state. */
fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * App routes: launch, history, settings, and the session detail screen opened from history or
 * the overlay. Detail back returns to the previous tab.
 */
@Composable
fun AppNavHost(
    navController: NavHostController,
    launchViewModel: LaunchImportViewModel,
    albumViewModel: AlbumImportViewModel = hiltViewModel(),
    darkTheme: Boolean = isSystemInDarkTheme(),
    modifier: Modifier = Modifier,
) {
    val reduced by rememberUpdatedState(rememberReducedMotion())
    val isImporting by albumViewModel.isImporting.collectAsStateWithLifecycle()
    val albumError by albumViewModel.error.collectAsStateWithLifecycle()
    val createdSessionId by albumViewModel.createdSessionId.collectAsStateWithLifecycle()
    // R61: single-image picker, no crop. A cancelled pick leaves the launch screen unchanged.
    var pickerOpen by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        pickerOpen = false
        uri?.let(albumViewModel::onImagePicked)
    }
    // One picker at a time: a double tap or a tap during an in-flight import must not open a
    // second picker whose result the single-flight import would silently drop.
    val launchPicker = {
        if (!albumViewModel.isImporting.value && !pickerOpen) {
            pickerOpen = true
            albumViewModel.clearError()
            launchViewModel.clearError()
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }
    // The import may finish after the user switched tabs: navigate from state, not a one-shot
    // event, so the answer still opens instead of being dropped.
    LaunchedEffect(createdSessionId) {
        val sessionId = createdSessionId ?: return@LaunchedEffect
        albumViewModel.onSessionNavigationHandled()
        navController.navigate(AppRoutes.session(sessionId)) {
            if (navController.currentDestination?.route == AppRoutes.CAMERA) {
                popUpTo(AppRoutes.CAMERA) { inclusive = true }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = AppRoutes.LAUNCH,
        modifier = modifier,
        // Top-level tabs handle their own entrances. Only the feedback stack needs a
        // coordinated exit and a reverse transition on back.
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
    ) {
        composable(AppRoutes.LAUNCH) {
            val context = LocalContext.current
            var cameraPermission by rememberSaveable { mutableStateOf(false) }
            fun openCamera() {
                cameraPermission = false
                navController.navigate(AppRoutes.CAMERA) { launchSingleTop = true }
            }
            if (cameraPermission) {
                CameraPermissionDialog(onClose = { cameraPermission = false }, onGranted = ::openCamera)
            }
            // Entering the launch destination dismisses a stale album error (e.g. after fixing
            // the key in settings and coming back to the launch tab).
            LaunchedEffect(Unit) { albumViewModel.clearError() }
            val isCapturing by launchViewModel.isCapturing.collectAsStateWithLifecycle()
            val error by launchViewModel.error.collectAsStateWithLifecycle()
            // A capture error (e.g. the overlay permission revoked while an import is in flight)
            // takes the single inline slot; drop any album error so it cannot resurface later.
            LaunchedEffect(error) { if (error != null) albumViewModel.clearError() }
            val permissionStatus by
                launchViewModel.permissionStatus.collectAsStateWithLifecycle()
            LaunchImportScreen(
                isCapturing = isCapturing,
                error = error,
                albumError = albumError,
                isImporting = isImporting,
                permissionStatus = permissionStatus,
                onStartCapture = {
                    albumViewModel.clearError()
                    launchViewModel.onCapturePressed()
                },
                onRetry = {
                    albumViewModel.clearError()
                    launchViewModel.onCapturePressed()
                },
                onImportAlbum = launchPicker,
                onOpenCamera = {
                    if (!pickerOpen && !albumViewModel.isImporting.value) {
                        albumViewModel.clearError()
                        launchViewModel.clearError()
                        if (context.cameraGranted()) openCamera() else cameraPermission = true
                    }
                },
                onAlbumErrorAction = { action ->
                    when (action) {
                        AlbumImportAction.Repick -> launchPicker()
                        AlbumImportAction.RetrySubmit -> albumViewModel.retry()
                        AlbumImportAction.OpenSettings -> {
                            albumViewModel.clearError()
                            navController.navigateToTab(AppRoutes.SETTINGS)
                        }
                    }
                },
                onOpenPermissions = { navController.navigateToTab(AppRoutes.SETTINGS) },
                onRefreshPermissions = launchViewModel::refreshPermissions,
                onExit = launchViewModel::onExitPressed,
            )
        }

        composable(AppRoutes.CAMERA) {
            CameraScreen(
                submitting = isImporting || createdSessionId != null,
                error = albumError,
                onPhoto = albumViewModel::onPhotoTaken,
                clearError = albumViewModel::clearError,
                onClose = { navController.popBackStack() },
                onSettings = {
                    albumViewModel.clearError()
                    navController.popBackStack()
                    navController.navigateToTab(AppRoutes.SETTINGS)
                },
            )
        }

        composable(AppRoutes.HISTORY) {
            val viewModel: HistoryViewModel = hiltViewModel()
            val sessions by viewModel.sessions.collectAsStateWithLifecycle()
            val query by viewModel.query.collectAsStateWithLifecycle()
            val usage by viewModel.usage.collectAsStateWithLifecycle()
            val isClearing by viewModel.isClearing.collectAsStateWithLifecycle()
            val clearFailed by viewModel.clearFailed.collectAsStateWithLifecycle()
            HistoryScreen(
                sessions = sessions,
                query = query,
                onSearch = viewModel::search,
                onDelete = viewModel::delete,
                onOpen = { sessionId ->
                    navController.navigate(AppRoutes.session(sessionId))
                },
                onGoCapture = { navController.navigateToTab(AppRoutes.LAUNCH) },
                usage = usage,
                isClearing = isClearing,
                clearFailed = clearFailed,
                onClearAll = viewModel::clearAll,
                onRefreshUsage = viewModel::refreshUsage,
            )
        }

        composable(
            route = AppRoutes.SETTINGS,
            exitTransition = {
                if (targetState.destination.route == AppRoutes.FEEDBACK) feedbackExit(true, reduced) else null
            },
            popEnterTransition = {
                if (initialState.destination.route == AppRoutes.FEEDBACK) feedbackEnter(false, reduced) else null
            },
        ) {
            val viewModel: SettingsViewModel = hiltViewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val testResult by viewModel.testResult.collectAsStateWithLifecycle()
            val keyHints by viewModel.keyHints.collectAsStateWithLifecycle()
            val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()
            val updateState by viewModel.updateState.collectAsStateWithLifecycle()
            SettingsScreen(
                builtInProvider = viewModel.builtInProvider,
                settings = settings,
                testResult = testResult,
                keyHints = keyHints,
                onSaveKey = { id, key -> viewModel.saveKey(id, key).await() },
                onSaveCustom = { url, model -> viewModel.saveCustom(url, model).await() },
                onSaveCustomKey = { url, model, key -> viewModel.saveCustomKey(url, model, key).await() },
                onTestCustomConnection = viewModel::testCustomConnection,
                onTestConnection = viewModel::testConnection,
                onSelectProvider = viewModel::selectProvider,
                onSetQuickMode = viewModel::setQuickMode,
                onSetTheme = viewModel::setTheme,
                onClearAllKeys = viewModel::clearAllKeys,
                permissionStatus = permissionStatus,
                onRefreshPermissions = viewModel::refreshPermissions,
                onOpenPermission = viewModel::openPermissionSettings,
                updateState = updateState,
                onCheckUpdates = viewModel::checkForUpdates,
                onFeedback = { navController.navigate(AppRoutes.FEEDBACK) { launchSingleTop = true } },
                onDownloadAndInstall = viewModel::downloadAndInstall,
            )
        }

        composable(
            route = AppRoutes.FEEDBACK,
            enterTransition = { feedbackEnter(true, reduced) },
            popExitTransition = { feedbackExit(false, reduced) },
        ) {
            FeedbackScreen(onBack = {
                if (navController.currentDestination?.route == AppRoutes.FEEDBACK) navController.popBackStack()
            })
        }

        composable(
            route = AppRoutes.SESSION,
            arguments = listOf(
                navArgument(AppRoutes.SESSION_ARG) { type = NavType.StringType },
            ),
        ) {
            val viewModel: SessionDetailViewModel = hiltViewModel()
            val session by viewModel.session.collectAsStateWithLifecycle()
            val messages by viewModel.messages.collectAsStateWithLifecycle()
            val state by viewModel.state.collectAsStateWithLifecycle()
            val isLoaded by viewModel.isLoaded.collectAsStateWithLifecycle()
            val actionRejected by viewModel.actionRejected.collectAsStateWithLifecycle()
            val deleted by viewModel.deleted.collectAsStateWithLifecycle()
            // A confirmed delete removes the row; leaving the detail is the only correct state.
            LaunchedEffect(deleted) {
                if (deleted) navController.popBackStack()
            }
            SessionDetailScreen(
                session = session,
                messages = messages,
                state = state,
                isLoaded = isLoaded,
                darkTheme = darkTheme,
                actionRejected = actionRejected,
                onBack = { navController.popBackStack() },
                onSend = viewModel::sendFollowUp,
                onStop = viewModel::stop,
                onRegenerate = viewModel::regenerate,
                onDelete = viewModel::delete,
                onOpenSettings = { navController.navigateToTab(AppRoutes.SETTINGS) },
            )
        }
    }
}
