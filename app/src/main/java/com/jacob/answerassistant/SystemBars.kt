package com.jacob.answerassistant

import android.graphics.Color
import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat

/**
 * Makes the gesture bar sit on the app's own background instead of a system scrim.
 *
 * `enableEdgeToEdge()` already draws content under the system bars, but the platform still
 * enforces a contrast scrim behind the navigation bar whenever the app's bar colour is
 * transparent — the white strip visible under the gesture pill (小白条没有沉浸). Disabling the
 * contrast enforcement and pinning the bar transparent lets the mesh background run edge to edge.
 */
internal fun applyImmersiveNavigationBar(window: Window) {
    window.navigationBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }
    // The app draws its own background under both bars; the system must not add its own scrim.
    WindowCompat.setDecorFitsSystemWindows(window, false)
}
