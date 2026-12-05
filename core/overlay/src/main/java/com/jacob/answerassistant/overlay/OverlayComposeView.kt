package com.jacob.answerassistant.overlay

import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView

/**
 * Host for the Compose content of an overlay window that exposes the raw touch stream before
 * Compose dispatches it to children.
 *
 * This is the only reliable place to observe overlay gestures: Compose calls
 * `requestDisallowInterceptTouchEvent(true)` once a child consumes movement, so a parent
 * ViewGroup cannot intercept, and Compose's own pointer events only carry window-local
 * coordinates that drift while the window is dragged.
 *
 * When the drag threshold is crossed the host sends `ACTION_CANCEL` to the child that owns the
 * press and consumes the rest of the stream. Without the cancel the button under the finger
 * still sees a press that barely moves in window-local coordinates, and a drag starting on a
 * pill or header button would also fire that button on release.
 */
internal class OverlayComposeView(context: Context) : FrameLayout(context) {

    val composeView = ComposeView(context)

    var dragInterceptor: OverlayDragInterceptor? = null

    private var cancelChildUntilUp = false

    init {
        addView(
            composeView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val interceptor = dragInterceptor ?: return super.dispatchTouchEvent(ev)

        val wasDragging = interceptor.isDragging
        interceptor.onTouchEvent(ev)
        val dragging = interceptor.isDragging

        if (dragging && !wasDragging) {
            cancelChildUntilUp = true
            sendCancelToChild(ev)
        }

        if (cancelChildUntilUp) {
            if (ev.actionMasked == MotionEvent.ACTION_UP ||
                ev.actionMasked == MotionEvent.ACTION_CANCEL
            ) {
                cancelChildUntilUp = false
            }
            return true
        }
        val handled = super.dispatchTouchEvent(ev)
        // The header is the drag area. A press there usually lands on no clickable child, and an
        // unhandled DOWN makes the input dispatcher hand the rest of the gesture to the window
        // below, so the drag would never see a MOVE. Claiming the DOWN keeps the stream here.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && interceptor.isTracking) return true
        return handled
    }

    /** Ends the child's gesture (button press, text selection) before the window drag starts. */
    private fun sendCancelToChild(ev: MotionEvent) {
        val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
        try {
            super.dispatchTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
    }
}
