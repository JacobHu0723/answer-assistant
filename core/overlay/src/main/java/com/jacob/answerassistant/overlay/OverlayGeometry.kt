package com.jacob.answerassistant.overlay

import kotlin.math.roundToInt

/** A window rectangle in screen pixels with its top-left corner in screen coordinates. */
data class OverlayRect(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * Rotation-safe geometry for the two overlay windows (Spec §14, I6).
 *
 * All values are pixels. The functions are pure so the portrait/landscape matrix, clamping and
 * edge choices are unit-tested without a device; the windows apply the returned rectangles.
 */
object OverlayGeometry {

    /** Full panel width: the screen minus [horizontalMargin], never negative. */
    fun panelWidth(screenW: Int, horizontalMargin: Int): Int =
        (screenW - horizontalMargin).coerceAtLeast(0)

    /**
     * Panel height: a measured content height capped at [fraction] of the screen. Without a
     * measurement the cap is used, matching the existing panel which sizes to the fraction.
     */
    fun panelHeight(screenH: Int, fraction: Float, contentHeight: Int? = null): Int {
        val cap = (screenH * fraction).roundToInt().coerceAtLeast(0)
        val measured = contentHeight?.takeIf { it > 0 } ?: return cap
        return measured.coerceAtMost(cap)
    }

    fun clampX(x: Int, screenW: Int, width: Int): Int =
        x.coerceIn(0, (screenW - width).coerceAtLeast(0))

    fun clampY(y: Int, screenH: Int, height: Int): Int =
        y.coerceIn(0, (screenH - height).coerceAtLeast(0))

    /**
     * Re-anchors the ordinary panel after a configuration change: the same width/height formula
     * as [AnswerPanelWindow.show], keeping the distance between the panel bottom and the screen
     * bottom so a bottom-anchored panel stays bottom-anchored across rotation. The top-left is
     * clamped so the whole window stays on screen.
     */
    fun reanchoredPanel(
        x: Int,
        y: Int,
        previousHeight: Int,
        previousScreenH: Int,
        screenW: Int,
        screenH: Int,
        horizontalMargin: Int,
        fraction: Float,
        contentHeight: Int? = null,
    ): OverlayRect {
        val width = panelWidth(screenW, horizontalMargin)
        val height = panelHeight(screenH, fraction, contentHeight)
        val bottomGap = (previousScreenH - y - previousHeight).coerceAtLeast(0)
        return OverlayRect(
            x = clampX(x, screenW, width),
            y = clampY(screenH - height - bottomGap, screenH, height),
            width = width,
            height = height,
        )
    }

    /**
     * The minimized edge handle: the edge it was minimized to, with the stored panel top clamped
     * into the safe vertical range of the new screen.
     */
    fun minimizedHandle(
        onLeftEdge: Boolean,
        lastPanelY: Int,
        screenW: Int,
        screenH: Int,
        handleSize: Int,
        edgeInset: Int,
    ): OverlayRect {
        val maxY = (screenH - handleSize - edgeInset).coerceAtLeast(edgeInset)
        return OverlayRect(
            x = if (onLeftEdge) 0 else (screenW - handleSize).coerceAtLeast(0),
            y = lastPanelY.coerceIn(edgeInset, maxY),
            width = handleSize,
            height = handleSize,
        )
    }

    /**
     * Snaps the pill back to an edge after a configuration change. The horizontal position is
     * scaled to the new screen width first, so a right-edge pill stays on the right rather than
     * jumping to the left on a wider screen, then the vertical position is clamped.
     */
    fun reanchoredPill(
        x: Int,
        y: Int,
        previousScreenW: Int,
        screenW: Int,
        screenH: Int,
        viewW: Int,
        viewH: Int,
        margin: Int,
    ): OverlayRect {
        val scaledX = if (previousScreenW > 0) {
            (x.toFloat() / previousScreenW * screenW).roundToInt()
        } else {
            x
        }
        val target = SnapMath.snapToEdge(
            x = scaledX.toFloat(),
            y = y.toFloat(),
            screenW = screenW,
            screenH = screenH,
            viewW = viewW,
            viewH = viewH,
            margin = margin,
        )
        return OverlayRect(
            x = target.x.roundToInt(),
            y = target.y.roundToInt(),
            width = viewW,
            height = viewH,
        )
    }
}
