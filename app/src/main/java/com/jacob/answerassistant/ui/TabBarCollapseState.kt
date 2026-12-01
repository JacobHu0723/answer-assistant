package com.jacob.answerassistant.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.collect

/** Idle time after scrolling stops before the tab bar expands again (R68). */
const val TabBarExpandDelayMs = 400L

/**
 * Collapse state of the floating tab bar (R68). Scrolling collapses the labels immediately;
 * [expandIfIdle] expands them only when no scroll is in progress.
 *
 * The idle delay lives in the caller ([AnswerApp]) so this class has a pure, unit-testable API.
 */
class TabBarCollapseState {
    var collapsed by mutableStateOf(false)
        private set

    var isScrolling by mutableStateOf(false)
        private set

    fun onScrolling(scrolling: Boolean) {
        isScrolling = scrolling
        if (scrolling) collapsed = true
    }

    fun expandIfIdle() {
        if (!isScrolling) collapsed = false
    }
}

/** Null in tests that render a screen directly; screens then leave the tab bar untouched. */
val LocalTabBarCollapseState = staticCompositionLocalOf<TabBarCollapseState?> { null }

/**
 * Reports a scroll container's activity to the app's [TabBarCollapseState]. It does nothing when
 * no state is provided, which is the case for screens rendered directly in tests.
 */
@Composable
fun ReportTabBarScrolling(isScrolling: () -> Boolean) {
    val collapseState = LocalTabBarCollapseState.current ?: return
    LaunchedEffect(collapseState) {
        snapshotFlow(isScrolling).collect { collapseState.onScrolling(it) }
    }
}
