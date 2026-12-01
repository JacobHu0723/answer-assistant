package com.jacob.answerassistant.overlay

import android.graphics.PointF
import kotlin.math.abs

/**
 * Geometry for the floating windows: edge snapping and the minimize thresholds.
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

    /**
     * True when a dragged window is within [threshold] px of the left or right edge.
     * Releasing there minimizes the answer panel into its edge handle.
     */
    fun shouldMinimizeAfterDrag(x: Float, screenW: Int, viewW: Int, threshold: Int): Boolean {
        val thresholdPx = threshold.toFloat()
        val leftDistance = x
        val rightDistance = (screenW - viewW).toFloat() - x
        return leftDistance < thresholdPx || rightDistance < thresholdPx
    }

    /**
     * True when the bottom edge of a dragged view (or a bare touch point with
     * [viewH] = 0) is within [threshold] px of the screen bottom.
     */
    fun isNearBottomEdge(y: Float, screenH: Int, viewH: Int, threshold: Int): Boolean {
        val bottom = y + viewH
        return (screenH - bottom) < threshold
    }
}
