package com.jacob.answerassistant.nav

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.jacob.answerassistant.ui.launch.LaunchImportScreen
import com.jacob.answerassistant.ui.launch.LaunchImportViewModel
import com.jacob.answerassistant.ui.settings.SettingsScreen

/** NavHost routes (R48). Detail is pushed on top of the current tab's back stack. */
object AppRoutes {
    const val LAUNCH = "launch"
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
 * App routes: launch (with the recent-session card), history, settings, and the session detail
 * screen opened from history or the recent card. Detail back returns to the previous tab.
 */
@Composable
fun AppNavHost(
    navController: NavHostController,
    launchViewModel: LaunchImportViewModel,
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
            LaunchImportScreen(
                isCapturing = isCapturing,
                error = error,
                recentSession = recentSession,
                onStartCapture = launchViewModel::onCapturePressed,
                onRetry = launchViewModel::onCapturePressed,
                onOpenRecent = { sessionId ->
                    navController.navigate(AppRoutes.session(sessionId))
                },
            )
        }

        composable(AppRoutes.HISTORY) {
            val viewModel: HistoryViewModel = hiltViewModel()
            val sessions by viewModel.sessions.collectAsStateWithLifecycle()
            var query by rememberSaveable { mutableStateOf("") }
            HistoryScreen(
                sessions = sessions,
                query = query,
                onSearch = { text ->
                    query = text
                    viewModel.search(text)
                },
                onDelete = viewModel::delete,
                onOpen = { sessionId ->
                    navController.navigate(AppRoutes.session(sessionId))
                },
                onGoCapture = { navController.navigateToTab(AppRoutes.LAUNCH) },
            )
        }

        composable(AppRoutes.SETTINGS) {
            SettingsScreen()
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
            SessionDetailScreen(
                session = session,
                messages = messages,
                state = state,
                onBack = { navController.popBackStack() },
                onSend = viewModel::sendFollowUp,
                onStop = viewModel::stop,
                onRegenerate = viewModel::regenerate,
            )
        }
    }
}
