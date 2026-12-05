package com.jacob.answerassistant.overlay

import android.view.MotionEvent
import kotlin.math.hypot

/**
 * Drag recognizer fed with the raw touch stream of an overlay window.
 *
 * The stream must come from [OverlayComposeView.dispatchTouchEvent], not from a Compose
 * pointerInput: Compose only reports window-local positions, and while the window follows the
 * finger its local origin changes every frame, so local deltas would cancel out. `MotionEvent`
 * raw coordinates are screen coordinates and stay stable while the window moves.
 *
 * The recognizer never consumes the event, so buttons inside the window still receive their taps.
 * A press becomes a drag only after [slopPx] of movement; [canStart] limits which touches may
 * drag (for example the panel header).
 */
internal class OverlayDragInterceptor(
    private val slopPx: Float,
    private val canStart: (localX: Float, localY: Float) -> Boolean = { _, _ -> true },
    private val onDown: (localX: Float, localY: Float) -> Unit = { _, _ -> },
    private val onDragStart: () -> Unit = {},
    private val onDrag: (dx: Float, dy: Float) -> Unit,
    private val onDragEnd: (screenX: Float, screenY: Float, velocityX: Float) -> Unit,
) {

    private var tracking = false
    private var dragging = false
    private var downScreenX = 0f
    private var downScreenY = 0f
    private var lastScreenX = 0f
    private var lastScreenY = 0f
    private var lastMoveTime = 0L

    /**
     * Smoothed horizontal velocity in px/ms, the prototype's `vx`. Updated on every move with the
     * same exponential average (`vx * 0.7 + delta / dt * 0.3`) so the dock decision can fling.
     */
    private var velocityX = 0f

    /** True while the window is being dragged; the host consumes the stream meanwhile. */
    val isDragging: Boolean
        get() = dragging

    /**
     * True while the press that started this stream may drag the window. The host claims such a
     * DOWN: the header often has no clickable child under the finger, and an unhandled DOWN makes
     * the input dispatcher hand the rest of the gesture to the window below.
     */
    val isTracking: Boolean
        get() = tracking

    fun onTouchEvent(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onDown(event.x, event.y)
                dragging = false
                tracking = canStart(event.x, event.y)
                if (tracking) {
                    downScreenX = event.rawX
                    downScreenY = event.rawY
                    lastScreenX = event.rawX
                    lastScreenY = event.rawY
                    lastMoveTime = event.eventTime
                    velocityX = 0f
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return
                if (!dragging) {
                    if (hypot(event.rawX - downScreenX, event.rawY - downScreenY) < slopPx) {
                        return
                    }
                    dragging = true
                    lastScreenX = event.rawX
                    lastScreenY = event.rawY
                    lastMoveTime = event.eventTime
                    onDragStart()
                    return
                }
                velocityX = OverlayGeometry.smoothedVelocity(
                    previous = velocityX,
                    deltaX = event.rawX - lastScreenX,
                    dtMs = (event.eventTime - lastMoveTime).toFloat(),
                )
                lastMoveTime = event.eventTime
                onDrag(event.rawX - lastScreenX, event.rawY - lastScreenY)
                lastScreenX = event.rawX
                lastScreenY = event.rawY
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (tracking && dragging) {
                    onDragEnd(event.rawX, event.rawY, velocityX)
                }
                tracking = false
                dragging = false
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch is not a window drag; stop tracking this gesture. A drag already in
                // progress still has to settle: the window may be hanging off an edge, and only
                // onDragEnd returns it to a legal resting place and drops the drag-only flag.
                if (tracking && dragging) {
                    // The extra finger is not where the window is: report the last position the
                    // drag actually reached.
                    onDragEnd(lastScreenX, lastScreenY, velocityX)
                }
                tracking = false
                dragging = false
            }
        }
    }
}
