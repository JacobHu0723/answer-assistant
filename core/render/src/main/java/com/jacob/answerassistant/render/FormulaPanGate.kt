package com.jacob.answerassistant.render

import android.graphics.Rect
import android.view.MotionEvent
import kotlin.math.abs

/**
 * Decides whether one gesture belongs to a horizontally scrollable display formula.
 *
 * A drag claims the gesture only when it is mostly horizontal, has passed the touch slop, and
 * started inside one of [rects]. Claiming asks the host to stop intercepting, so the enclosing
 * Compose scroll never starts, while the WebView keeps its own touch stream and the formula still
 * scrolls natively. A vertical drag, or a horizontal one that starts on ordinary text, is left
 * alone and the host scrolls as before.
 */
internal class FormulaPanGate(
    private val touchSlop: Int,
    private val rects: () -> List<Rect>,
    private val requestDisallow: (Boolean) -> Unit,
) {

    private var downX = 0f
    private var downY = 0f
    private var claimed = false

    /** Feeds one event of the gesture. Never consumes or returns anything: the view owns that. */
    fun onTouchEvent(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                claimed = false
            }

            MotionEvent.ACTION_MOVE -> if (!claimed && claims(ev.x, ev.y)) {
                claimed = true
                requestDisallow(true)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (claimed) {
                claimed = false
                requestDisallow(false)
            }
        }
    }

    private fun claims(x: Float, y: Float): Boolean {
        val dx = abs(x - downX)
        val dy = abs(y - downY)
        if (dx <= touchSlop || dx <= dy) return false
        val left = downX.toInt()
        val top = downY.toInt()
        return rects().any { it.contains(left, top) }
    }
}
