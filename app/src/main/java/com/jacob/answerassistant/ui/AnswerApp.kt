package com.jacob.answerassistant.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.jacob.answerassistant.R
import com.jacob.answerassistant.ui.history.HistoryScreen
import com.jacob.answerassistant.ui.launch.LaunchImportScreen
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

@Composable
fun AnswerApp() {
    MaterialTheme {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: TopLevelDestination.Launch.route

        Scaffold(
            bottomBar = {
                // Temporary NavigationBar; replaced by the floating tab bar in Task 2.
                NavigationBar {
                    TopLevelDestination.entries.forEach { destination ->
                        NavigationBarItem(
                            selected = currentRoute == destination.route,
                            onClick = {
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(destination.icon, contentDescription = null) },
                            label = { Text(stringResource(destination.labelRes)) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = TopLevelDestination.Launch.route,
                modifier = Modifier.padding(innerPadding),
            ) {
                composable(TopLevelDestination.Launch.route) { LaunchImportScreen() }
                composable(TopLevelDestination.History.route) { HistoryScreen() }
                composable(TopLevelDestination.Settings.route) { SettingsScreen() }
            }
        }
    }
}
