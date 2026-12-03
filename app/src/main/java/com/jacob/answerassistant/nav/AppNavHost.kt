package com.jacob.answerassistant.nav

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.jacob.answerassistant.ui.history.HistoryScreen
import com.jacob.answerassistant.ui.history.HistoryViewModel
import com.jacob.answerassistant.ui.history.SessionDetailScreen
import com.jacob.answerassistant.ui.history.SessionDetailViewModel
import com.jacob.answerassistant.ui.launch.AlbumEvent
import com.jacob.answerassistant.ui.launch.AlbumImportScreen
import com.jacob.answerassistant.ui.launch.AlbumImportViewModel
import com.jacob.answerassistant.ui.launch.LaunchImportScreen
import com.jacob.answerassistant.ui.launch.LaunchImportViewModel
import com.jacob.answerassistant.ui.settings.SettingsScreen
import com.jacob.answerassistant.ui.settings.SettingsViewModel

/** NavHost routes (R48). Detail is pushed on top of the current tab's back stack. */
object AppRoutes {
    const val LAUNCH = "launch"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val ALBUM = "album"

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
 * App routes: launch (with the recent-session card), history, settings, and the session detail
 * screen opened from history or the recent card. Detail back returns to the previous tab.
 */
@Composable
fun AppNavHost(
    navController: NavHostController,
    launchViewModel: LaunchImportViewModel,
    darkTheme: Boolean = isSystemInDarkTheme(),
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = AppRoutes.LAUNCH,
        modifier = modifier,
    ) {
        composable(AppRoutes.LAUNCH) {
            val isCapturing by launchViewModel.isCapturing.collectAsStateWithLifecycle()
            val error by launchViewModel.error.collectAsStateWithLifecycle()
            val recentSession by launchViewModel.recentSession.collectAsStateWithLifecycle()
            val showFullScreenHint by
                launchViewModel.showFullScreenHint.collectAsStateWithLifecycle()
            LaunchImportScreen(
                isCapturing = isCapturing,
                error = error,
                recentSession = recentSession,
                showFullScreenHint = showFullScreenHint,
                onStartCapture = launchViewModel::onCapturePressed,
                onRetry = launchViewModel::onCapturePressed,
                onImportAlbum = { navController.navigate(AppRoutes.ALBUM) },
                onOpenRecent = { sessionId ->
                    navController.navigate(AppRoutes.session(sessionId))
                },
                onExit = launchViewModel::onExitPressed,
                onConfirmFullScreenHint = launchViewModel::confirmFullScreenHint,
                onDismissFullScreenHint = launchViewModel::dismissFullScreenHint,
            )
        }

        composable(AppRoutes.ALBUM) {
            val viewModel: AlbumImportViewModel = hiltViewModel()
            val previewUri by viewModel.previewUri.collectAsStateWithLifecycle()
            val isSubmitting by viewModel.isSubmitting.collectAsStateWithLifecycle()
            val error by viewModel.error.collectAsStateWithLifecycle()
            // R61: single-image picker, no crop. A cancelled pick leaves the screen unchanged.
            val picker = rememberLauncherForActivityResult(
                ActivityResultContracts.PickVisualMedia(),
            ) { uri -> uri?.let(viewModel::onImagePicked) }
            LaunchedEffect(viewModel) {
                viewModel.events.collect { event ->
                    when (event) {
                        AlbumEvent.OpenPicker -> picker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )

                        is AlbumEvent.NavigateToSession ->
                            navController.navigate(AppRoutes.session(event.sessionId)) {
                                // The album entry is finished once its session exists: Back from
                                // the answer returns to the launch tab, not the stale preview.
                                popUpTo(AppRoutes.ALBUM) { inclusive = true }
                            }
                    }
                }
            }
            AlbumImportScreen(
                previewUri = previewUri,
                isSubmitting = isSubmitting,
                error = error,
                onPick = viewModel::onPickPressed,
                onSubmit = viewModel::submit,
                onRetry = viewModel::submit,
                onBack = { navController.popBackStack() },
            )
        }

        composable(AppRoutes.HISTORY) {
            val viewModel: HistoryViewModel = hiltViewModel()
            val sessions by viewModel.sessions.collectAsStateWithLifecycle()
            val query by viewModel.query.collectAsStateWithLifecycle()
            HistoryScreen(
                sessions = sessions,
                query = query,
                onSearch = viewModel::search,
                onDelete = viewModel::delete,
                onOpen = { sessionId ->
                    navController.navigate(AppRoutes.session(sessionId))
                },
                onGoCapture = { navController.navigateToTab(AppRoutes.LAUNCH) },
            )
        }

        composable(AppRoutes.SETTINGS) {
            val viewModel: SettingsViewModel = hiltViewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val testResult by viewModel.testResult.collectAsStateWithLifecycle()
            val keyHints by viewModel.keyHints.collectAsStateWithLifecycle()
            val customError by viewModel.customError.collectAsStateWithLifecycle()
            val historyUsage by viewModel.historyUsage.collectAsStateWithLifecycle()
            val isClearingHistory by viewModel.isClearingHistory.collectAsStateWithLifecycle()
            val clearHistoryFailed by viewModel.clearHistoryFailed.collectAsStateWithLifecycle()
            val permissionStatus by viewModel.permissionStatus.collectAsStateWithLifecycle()
            val updateState by viewModel.updateState.collectAsStateWithLifecycle()
            SettingsScreen(
                providers = viewModel.providers,
                settings = settings,
                testResult = testResult,
                keyHints = keyHints,
                customError = customError,
                onSaveKey = viewModel::saveKey,
                onClearKey = viewModel::clearKey,
                onSaveCustom = viewModel::saveCustom,
                onTestConnection = viewModel::testConnection,
                onSelectProvider = viewModel::selectProvider,
                onSetQuickMode = viewModel::setQuickMode,
                onSetTheme = viewModel::setTheme,
                onClearAllKeys = viewModel::clearAllKeys,
                historyUsage = historyUsage,
                isClearingHistory = isClearingHistory,
                clearHistoryFailed = clearHistoryFailed,
                onClearAllHistory = viewModel::clearAllHistory,
                permissionStatus = permissionStatus,
                onRefreshPermissions = viewModel::refreshPermissions,
                onOpenPermission = viewModel::openPermissionSettings,
                updateState = updateState,
                onCheckUpdates = viewModel::checkForUpdates,
                onDownloadAndInstall = viewModel::downloadAndInstall,
            )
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
