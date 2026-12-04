package com.jacob.answerassistant.overlay

import android.view.WindowManager

/**
 * Window-flag edits for the floating windows.
 *
 * `FLAG_LAYOUT_NO_LIMITS` is the only way an overlay window's real frame may leave the display:
 * without it `WindowManager` fits the frame back inside (AOSP `WindowLayout.computeFrames` sets
 * `fitToDisplay` for every non-`TYPE_BASE_APPLICATION` window that lacks the flag). The prototype
 * lets a dragged window hang 64px off an edge, so the panel and the pill set it for the duration
 * of a drag and drop it again once the window has settled.
 */
internal object OverlayWindowFlags {

    fun withNoLimits(flags: Int, enabled: Boolean): Int =
        if (enabled) {
            flags or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        } else {
            flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
        }
}
