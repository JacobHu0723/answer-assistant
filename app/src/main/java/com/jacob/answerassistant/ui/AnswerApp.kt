package com.jacob.answerassistant.ui

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.jacob.answerassistant.R
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsSource
import com.jacob.answerassistant.designsystem.component.FloatingTabBar
import com.jacob.answerassistant.designsystem.component.MeshBackground
import com.jacob.answerassistant.designsystem.component.TabItem
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.designsystem.theme.rememberReducedMotion
import com.jacob.answerassistant.nav.AppNavHost
import com.jacob.answerassistant.nav.AppRoutes
import com.jacob.answerassistant.nav.navigateToTab
import com.jacob.answerassistant.ui.launch.LaunchImportViewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild

private enum class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    Launch(AppRoutes.LAUNCH, R.string.tab_launch, AnswerIcons.ScanFrame, AnswerIcons.ScanFilled),
    History(AppRoutes.HISTORY, R.string.tab_history, AnswerIcons.Clock, AnswerIcons.ClockFilled),
    Settings(AppRoutes.SETTINGS, R.string.tab_settings, AnswerIcons.Gear, AnswerIcons.GearFilled),
}

/**
 * Resolves the app-wide dark flag: follow the system when selected, otherwise the explicit
 * light/dark choice (R57).
 */
internal fun resolveDarkTheme(settings: AppSettings, systemInDarkTheme: Boolean): Boolean =
    if (settings.followSystemTheme) systemInDarkTheme else settings.darkTheme

/**
 * App shell: the warm mesh background, the floating tab bar, the launch screen wired to
 * [LaunchImportViewModel], the history and session detail routes, and routing for a `route`
 * intent extra sent when the overlay settings shortcut asks for the settings tab.
 */
@Composable
fun AnswerApp(
    viewModel: LaunchImportViewModel,
    settingsSource: SettingsSource,
    pendingRoute: String? = null,
    onRouteConsumed: () -> Unit = {},
) {
    // R57: theme is app-wide and reacts to settings without a restart.
    val settings by settingsSource.settings.collectAsState(initial = AppSettings())
    val darkTheme = resolveDarkTheme(settings, isSystemInDarkTheme())

    // An explicit in-app theme can differ from the system's initial edge-to-edge icon colors.
    val view = LocalView.current
    LaunchedEffect(view, darkTheme) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }

    AnswerTheme(darkTheme = darkTheme) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: AppRoutes.LAUNCH

        // R67: the app module owns Haze; designsystem only receives the resulting Modifier.
        val hazeState = remember { HazeState() }
        val appColors = LocalAppColors.current
        val meshBase = appColors.meshBase
        val tabBarTint = if (appColors.isDark) {
            Color(0xFF2B2D39).copy(alpha = 0.36f)
        } else {
            Color(0xFFF9FCFF).copy(alpha = 0.36f)
        }
        val tabBarHaze = Modifier.hazeChild(state = hazeState) {
            backgroundColor = meshBase
            blurRadius = 24.dp
            noiseFactor = 0.018f
            tints = listOf(HazeTint(tabBarTint))
            // GlassSurface already draws the translucent fill used when blur is unavailable
            // (API 29-30), so the fallback must not tint the surface a second time (R67).
            fallbackTint = HazeTint(Color.Transparent)
        }

        LaunchedEffect(pendingRoute) {
            if (pendingRoute != null) {
                navController.navigateToTab(pendingRoute)
                onRouteConsumed()
            }
        }

        val tabs = listOf(
            TabItem(
                route = TopLevelDestination.Launch.route,
                label = stringResource(TopLevelDestination.Launch.labelRes),
                icon = TopLevelDestination.Launch.icon,
                selectedIcon = TopLevelDestination.Launch.selectedIcon,
            ),
            TabItem(
                route = TopLevelDestination.History.route,
                label = stringResource(TopLevelDestination.History.labelRes),
                icon = TopLevelDestination.History.icon,
                selectedIcon = TopLevelDestination.History.selectedIcon,
            ),
            TabItem(
                route = TopLevelDestination.Settings.route,
                label = stringResource(TopLevelDestination.Settings.labelRes),
                icon = TopLevelDestination.Settings.icon,
                selectedIcon = TopLevelDestination.Settings.selectedIcon,
            ),
        )
        // The detail screen is not a tab; hiding the bar keeps it out of the answer content.
        val showTabBar = tabs.any { it.route == currentRoute }
        // The detail composer is a bottom scrim that must run under the gesture bar, so that
        // route alone keeps the window's full height; the tab screens stay above the system bar.
        val isDetail = currentRoute == AppRoutes.SESSION

        Box(modifier = Modifier.fillMaxSize()) {
            // Capture both the warm mesh backdrop and scrolling screen content into hazeState,
            // while keeping FloatingTabBar outside as a sibling so it never blurs itself.
            MeshBackground(modifier = Modifier.haze(hazeState)) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = Color.Transparent,
                ) { innerPadding ->
                    AppNavHost(
                        navController = navController,
                        launchViewModel = viewModel,
                        darkTheme = darkTheme,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = innerPadding.calculateTopPadding(),
                                bottom = if (isDetail) {
                                    0.dp
                                } else {
                                    innerPadding.calculateBottomPadding()
                                },
                            ),
                    )
                }
            }

            val reduced = rememberReducedMotion()
            val routeTransition = updateTransition(currentRoute, label = "tabBarRoute")
            routeTransition.AnimatedVisibility(
                visible = { route -> tabs.any { it.route == route } },
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = if (!reduced && routeTransition.currentState == AppRoutes.FEEDBACK) {
                    fadeIn(tween(140, 65)) +
                        slideInVertically(tween(Tokens.ScreenEnterDurationMs, 45, Tokens.EaseOut)) { it / 3 }
                } else EnterTransition.None,
                exit = if (!reduced && currentRoute == AppRoutes.FEEDBACK) {
                    fadeOut(tween(95)) + slideOutVertically(tween(145)) { it / 3 }
                } else ExitTransition.None,
            ) {
                FloatingTabBar(
                    items = tabs,
                    selectedRoute = if (showTabBar) currentRoute else routeTransition.currentState,
                    onSelect = { if (showTabBar) navController.navigateToTab(it) },
                    glassModifier = tabBarHaze,
                )
            }
        }
    }
}
