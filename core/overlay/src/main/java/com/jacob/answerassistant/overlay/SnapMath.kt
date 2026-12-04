package com.jacob.answerassistant.overlay

import android.graphics.PointF
import kotlin.math.abs

/**
 * Geometry for the floating windows: edge snapping after a configuration change.
 *
 * All values are in pixels and use the window's top-left position, so the same math
 * works for the pill and for the answer panel.
 */
object SnapMath {

    /**
     * Snaps [x] to the nearer horizontal edge, keeping [margin] px of inset, and
     * clamps [y] so the view stays inside the screen with the same margin.
     */
    fun snapToEdge(
        x: Float,
        y: Float,
        screenW: Int,
        screenH: Int,
        viewW: Int,
        viewH: Int,
        margin: Int,
    ): PointF {
        val marginPx = margin.toFloat()
        val maxX = (screenW - viewW - margin).coerceAtLeast(margin)
        val maxY = (screenH - viewH - margin).coerceAtLeast(margin)
        val leftDistance = abs(x - marginPx)
        val rightDistance = abs((screenW - viewW - margin).toFloat() - x)
        val snappedX = if (leftDistance <= rightDistance) marginPx else maxX.toFloat()
        return PointF(snappedX, y.coerceIn(marginPx, maxY.toFloat()))
    }
}
