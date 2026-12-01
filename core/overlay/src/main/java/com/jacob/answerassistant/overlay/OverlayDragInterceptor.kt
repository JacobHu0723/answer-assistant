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
    private val onDragEnd: (screenX: Float, screenY: Float) -> Unit,
) {

    private var tracking = false
    private var dragging = false
    private var downScreenX = 0f
    private var downScreenY = 0f
    private var lastScreenX = 0f
    private var lastScreenY = 0f

    /** True while the window is being dragged; the host consumes the stream meanwhile. */
    val isDragging: Boolean
        get() = dragging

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
                    onDragStart()
                    return
                }
                onDrag(event.rawX - lastScreenX, event.rawY - lastScreenY)
                lastScreenX = event.rawX
                lastScreenY = event.rawY
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (tracking && dragging) {
                    onDragEnd(event.rawX, event.rawY)
                }
                tracking = false
                dragging = false
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch is not a window drag; stop tracking this gesture.
                tracking = false
                dragging = false
            }
        }
    }
}
