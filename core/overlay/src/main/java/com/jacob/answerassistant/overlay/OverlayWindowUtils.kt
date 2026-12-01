package com.jacob.answerassistant.overlay

import android.content.Context
import android.graphics.Point
import android.os.Build
import android.view.WindowManager
import kotlin.math.roundToInt

/** Converts dp to whole pixels for the window layouts. */
internal fun Context.dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()

/** Full screen size including system bars; overlay windows are positioned against it. */
internal fun screenSize(context: Context): Point {
    val windowManager = context.getSystemService(WindowManager::class.java)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = windowManager.currentWindowMetrics.bounds
        Point(bounds.width(), bounds.height())
    } else {
        val metrics = context.resources.displayMetrics
        Point(metrics.widthPixels, metrics.heightPixels)
    }
}
