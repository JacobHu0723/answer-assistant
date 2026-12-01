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
 */
internal class OverlayComposeView(context: Context) : FrameLayout(context) {

    val composeView = ComposeView(context)

    var onTouchEvent: ((MotionEvent) -> Unit)? = null

    init {
        addView(
            composeView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        onTouchEvent?.invoke(ev)
        return super.dispatchTouchEvent(ev)
    }
}
