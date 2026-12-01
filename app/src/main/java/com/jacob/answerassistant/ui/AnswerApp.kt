package com.jacob.answerassistant.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.jacob.answerassistant.R
import com.jacob.answerassistant.designsystem.component.FloatingTabBar
import com.jacob.answerassistant.designsystem.component.TabItem
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.ui.history.HistoryScreen
import com.jacob.answerassistant.ui.launch.LaunchImportScreen
import com.jacob.answerassistant.ui.launch.LaunchImportViewModel
import com.jacob.answerassistant.ui.settings.SettingsScreen

private enum class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    Launch("launch", R.string.tab_launch, Icons.Filled.Search),
    History("history", R.string.tab_history, Icons.Filled.DateRange),
    Settings("settings", R.string.tab_settings, Icons.Filled.Settings),
}

/**
 * App shell: bottom tabs, the launch screen wired to [LaunchImportViewModel], and routing for a
 * `route` intent extra sent when the overlay settings shortcut asks for the settings tab.
 */
@Composable
fun AnswerApp(
    viewModel: LaunchImportViewModel,
    pendingRoute: String? = null,
    onRouteConsumed: () -> Unit = {},
) {
    AnswerTheme {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: TopLevelDestination.Launch.route

        LaunchedEffect(pendingRoute) {
            if (pendingRoute != null) {
                navController.navigate(pendingRoute) { launchSingleTop = true }
                onRouteConsumed()
            }
        }

        val tabs = listOf(
            TabItem(
                route = TopLevelDestination.Launch.route,
                label = stringResource(TopLevelDestination.Launch.labelRes),
                icon = TopLevelDestination.Launch.icon,
            ),
            TabItem(
                route = TopLevelDestination.History.route,
                label = stringResource(TopLevelDestination.History.labelRes),
                icon = TopLevelDestination.History.icon,
            ),
            TabItem(
                route = TopLevelDestination.Settings.route,
                label = stringResource(TopLevelDestination.Settings.labelRes),
                icon = TopLevelDestination.Settings.icon,
            ),
        )

        val onSelect: (String) -> Unit = { route ->
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = TopLevelDestination.Launch.route,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    composable(TopLevelDestination.Launch.route) {
                        val isCapturing by viewModel.isCapturing.collectAsStateWithLifecycle()
                        val error by viewModel.error.collectAsStateWithLifecycle()
                        LaunchImportScreen(
                            isCapturing = isCapturing,
                            error = error,
                            onStartCapture = viewModel::onCapturePressed,
                            onRetry = viewModel::onCapturePressed,
                        )
                    }
                    composable(TopLevelDestination.History.route) { HistoryScreen() }
                    composable(TopLevelDestination.Settings.route) { SettingsScreen() }
                }
            }

            FloatingTabBar(
                items = tabs,
                selectedRoute = currentRoute,
                onSelect = onSelect,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
