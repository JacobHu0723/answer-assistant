package com.jacob.answerassistant.overlay

import kotlin.math.roundToInt

/** A window rectangle in screen pixels with its top-left corner in screen coordinates. */
data class OverlayRect(val x: Int, val y: Int, val width: Int, val height: Int)

/** Screen edge a floating window docks to when it is dragged or flung out (prototype `hideTo`). */
enum class DockSide { Left, Right }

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
     * Panel height: a measured content height, bounded by the prototype's 526dp reference and by
     * [fraction] of the screen, whichever is smaller. Without a measurement the bound is used.
     */
    fun panelHeight(
        screenH: Int,
        fraction: Float,
        contentHeight: Int? = null,
        referenceHeight: Int? = null,
    ): Int {
        val fractionCap = (screenH * fraction).roundToInt().coerceAtLeast(0)
        val cap = referenceHeight?.takeIf { it > 0 }?.let { minOf(it, fractionCap) } ?: fractionCap
        val measured = contentHeight?.takeIf { it > 0 } ?: return cap
        return measured.coerceAtMost(cap)
    }

    fun clampX(x: Int, screenW: Int, width: Int): Int =
        x.coerceIn(0, (screenW - width).coerceAtLeast(0))

    fun clampY(y: Int, screenH: Int, height: Int): Int =
        y.coerceIn(0, (screenH - height).coerceAtLeast(0))

    // --- Dock-to-edge (prototype `initFloatingDrag`, `hideTo`, `initArrowDrag`) ---------------

    /**
     * Horizontal bound of a window being dragged. Unlike [clampX] the prototype lets the window
     * hang [sliver] px off either side (`clamp(startLeft + dx, -w + 64, size.w - 64)`), so a
     * release past the edge can be told apart from an ordinary drag.
     */
    fun clampDragX(x: Int, screenW: Int, viewW: Int, sliver: Int): Int {
        val min = -viewW + sliver
        val max = screenW - sliver
        return maxOf(min, minOf(max, x))
    }

    /**
     * Vertical bound of a window being dragged: never above the top edge, but allowed to hang
     * [sliver] px below the bottom (`clamp(startTop + dy, 0, size.h - 64)`). Keeping the top edge
     * on screen keeps the panel's grab handle reachable.
     */
    fun clampDragY(y: Int, screenH: Int, viewH: Int, sliver: Int): Int {
        val max = screenH - sliver
        return maxOf(0, minOf(max, y))
    }

    /**
     * Smoothed horizontal velocity in px/ms, matching the prototype's
     * `vx = vx * 0.7 + ((clientX - lastX) / dt) * 0.3`. A zero-length frame keeps the previous
     * value instead of dividing by zero.
     */
    fun smoothedVelocity(previous: Float, deltaX: Float, dtMs: Float): Float =
        if (dtMs <= 0f) previous else previous * 0.7f + (deltaX / dtMs) * 0.3f

    /**
     * Where a released window docks, or null when it rebounds into the screen.
     *
     * `center` is the window's horizontal centre. A window released past an edge always docks;
     * a fast fling (`|vx| > 0.5` px/ms) docks when the velocity projection
     * (`center + vx * 160`) crosses 35% / 65% of the screen width.
     */
    fun dockSideAfterDrag(center: Float, screenW: Int, velocityX: Float): DockSide? {
        val projected = center + velocityX * FLING_PROJECTION_MS
        val flung = kotlin.math.abs(velocityX) > FLING_VELOCITY_THRESHOLD
        return when {
            center < 0f || (flung && velocityX < 0f && projected < screenW * 0.35f) ->
                DockSide.Left

            center > screenW || (flung && velocityX > 0f && projected > screenW * 0.65f) ->
                DockSide.Right

            else -> null
        }
    }

    /** The resting place of a docked window: [gap] px inside its edge, top clamped on screen. */
    fun dockedRect(
        side: DockSide,
        top: Int,
        screenW: Int,
        screenH: Int,
        viewW: Int,
        viewH: Int,
        gap: Int,
    ): OverlayRect = OverlayRect(
        x = if (side == DockSide.Left) gap else screenW - viewW - gap,
        y = top.coerceIn(0, (screenH - viewH).coerceAtLeast(0)),
        width = viewW,
        height = viewH,
    )

    /**
     * Where a released window that does not dock settles: [gap] px inside every edge
     * (prototype `edgeGap = 14`). A window wider than the screen collapses to the left gap,
     * exactly like the prototype's `clamp(value, min, max)` when `min > max`.
     */
    fun snapWithinScreen(
        x: Int,
        y: Int,
        screenW: Int,
        screenH: Int,
        viewW: Int,
        viewH: Int,
        gap: Int,
    ): OverlayRect = OverlayRect(
        x = maxOf(gap, minOf(screenW - viewW - gap, x)),
        y = maxOf(gap, minOf(screenH - viewH - gap, y)),
        width = viewW,
        height = viewH,
    )

    /**
     * Top of the edge arrow while the window is docked. The panel passes its `arrowOffset`
     * (110px below the panel top); the pill centres the arrow on itself (`top + h/2 - 29`).
     */
    fun edgeArrowTop(windowTop: Int, offset: Int, screenH: Int, arrowH: Int): Int =
        (windowTop + offset).coerceIn(0, (screenH - arrowH).coerceAtLeast(0))

    /** The arrow is flush with its edge (prototype `.edge-arrow.left { left: 0 }`). */
    fun edgeArrowRect(
        side: DockSide,
        top: Int,
        screenW: Int,
        width: Int,
        height: Int,
    ): OverlayRect = OverlayRect(
        x = if (side == DockSide.Left) 0 else (screenW - width).coerceAtLeast(0),
        y = top,
        width = width,
        height = height,
    )

    /**
     * Width of the arrow while the user pulls it inward: it stretches from the edge-side base by
     * up to [maxStretch] px (prototype `42 + inward`, inward clamped to 56). Pulling outward does
     * not shrink it below the base.
     */
    fun stretchedArrowWidth(baseWidth: Int, inward: Float, maxStretch: Int): Int =
        baseWidth + inward.coerceIn(0f, maxStretch.toFloat()).toInt()

    /** Releasing the arrow past [threshold] px of inward travel expands the docked window. */
    fun arrowExpands(inward: Float, threshold: Int): Boolean = inward > threshold

    private const val FLING_PROJECTION_MS = 160f
    private const val FLING_VELOCITY_THRESHOLD = 0.5f

    /**
     * Re-anchors the ordinary panel after a configuration change: the same width/height formula
     * as [AnswerPanelWindow.show], keeping the panel's top inset so a top-anchored panel (the
     * prototype pins `.panel` to `top: 120px`) stays put across rotation. The top-left is clamped
     * so the whole window stays on screen.
     */
    fun reanchoredPanel(
        x: Int,
        y: Int,
        screenW: Int,
        screenH: Int,
        horizontalMargin: Int,
        fraction: Float,
        contentHeight: Int? = null,
        referenceHeight: Int? = null,
    ): OverlayRect {
        val width = panelWidth(screenW, horizontalMargin)
        val height = panelHeight(screenH, fraction, contentHeight, referenceHeight)
        return OverlayRect(
            x = clampX(x, screenW, width),
            y = clampY(y, screenH, height),
            width = width,
            height = height,
        )
    }

    /**
     * The one-shot drag hint: a bubble centred over the panel's grab handle, its tail pointing
     * down at it, kept on screen horizontally and never above the top edge (prototype
     * `.drag-hint`).
     */
    fun dragHintRect(
        panelX: Int,
        panelWidth: Int,
        panelTop: Int,
        screenW: Int,
        hintW: Int,
        hintH: Int,
        gap: Int,
    ): OverlayRect {
        val centred = panelX + (panelWidth - hintW) / 2
        return OverlayRect(
            x = centred.coerceIn(0, (screenW - hintW).coerceAtLeast(0)),
            y = (panelTop - hintH - gap).coerceAtLeast(0),
            width = hintW,
            height = hintH,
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
