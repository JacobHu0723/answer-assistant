package com.jacob.answerassistant.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.overlay.ui.DragHintContent
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The one-shot 按住顶部拖动 hint window (prototype `.drag-hint`).
 *
 * It is a separate, non-touchable overlay because the prototype draws the bubble above the panel
 * (`top: 74px`) with a tail pointing down at the panel's grab handle. The window sizes itself to
 * the content and is positioned by [OverlayGeometry.dragHintRect].
 */
class DragHintWindow(
    private val context: Context,
    darkTheme: Boolean = false,
) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val scope = MainScope()
    private val hintDarkTheme = mutableStateOf(darkTheme)
    private val visibleState = mutableStateOf(false)

    private var root: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var params: WindowManager.LayoutParams? = null
    private var lifetime: Job? = null

    /** The pending 220ms fade-out. A re-show must cancel it or it would remove the new bubble. */
    private var fadeJob: Job? = null

    /** Panel rectangle the bubble is anchored to, re-applied once the wrap-content box is known. */
    private var anchor: OverlayRect? = null

    /**
     * Shows the hint above the panel at [panelRect] and hides it again after
     * [Tokens.DragHintDurationMs]. The prototype waits [Tokens.DragHintDelayMs] after the panel
     * opens (`setTimeout(showDragHint, 500)`), so the bubble never competes with the entrance
     * animation. Idempotent: a second call while it is showing only repositions.
     *
     * @return false when the overlay window could not be added, so the caller does not spend its
     *   once-per-session latch on a bubble the user never saw.
     */
    fun show(panelRect: OverlayRect): Boolean {
        if (root == null && !attach()) return false
        reposition(panelRect)
        // A pending fade-out from a previous show would remove the window under the new bubble.
        fadeJob?.cancel()
        fadeJob = null
        lifetime?.cancel()
        lifetime = scope.launch {
            delay(Tokens.DragHintDelayMs)
            visibleState.value = true
            delay(Tokens.DragHintDurationMs)
            // Inlined rather than calling hide(): hide() would cancel this very job.
            lifetime = null
            fadeOut()
        }
        return true
    }

    /** Re-anchors the bubble after a configuration change; a no-op while it is not showing. */
    fun reposition(panelRect: OverlayRect) {
        if (root == null) return
        position(panelRect)
    }

    /** Re-themes an open hint so a light/dark flip does not leave it out of step with the panel. */
    fun setDarkTheme(dark: Boolean) {
        hintDarkTheme.value = dark
    }

    /** Fades the hint out and cancels its lifetime; safe to call at any time. */
    fun hide() {
        lifetime?.cancel()
        lifetime = null
        fadeOut()
    }

    /** Starts the 200ms fade and removes the window once it has played. */
    private fun fadeOut() {
        if (root == null) return
        visibleState.value = false
        fadeJob?.cancel()
        fadeJob = scope.launch {
            delay(HINT_FADE_OUT_MS)
            fadeJob = null
            if (!visibleState.value) remove()
        }
    }

    /** Drops the window immediately, cancelling any pending lifetime. */
    fun remove() {
        lifetime?.cancel()
        lifetime = null
        fadeJob?.cancel()
        fadeJob = null
        visibleState.value = false
        val view = root ?: return
        runCatching { windowManager.removeView(view) }
        lifecycleOwner?.destroy()
        root = null
        lifecycleOwner = null
        params = null
        anchor = null
    }

    /** Cancels the internal scope; call when the controller tears its overlays down. */
    fun destroy() {
        remove()
        scope.cancel()
    }

    /** The window's composited opacity; must stay 1 so the bubble is a solid surface. */
    @androidx.annotation.VisibleForTesting
    internal val windowAlphaForTest: Float
        get() = params?.alpha ?: 1f

    private fun attach(): Boolean {
        val owner = OverlayLifecycleOwner()
        val windowView = OverlayComposeView(context)
        windowView.setViewTreeLifecycleOwner(owner)
        windowView.setViewTreeSavedStateRegistryOwner(owner)
        windowView.composeView.apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
            )
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                AnswerTheme(darkTheme = hintDarkTheme.value) {
                    DragHintContent(visible = visibleState.value)
                }
            }
        }

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Purely informational: it must never eat a touch meant for the app underneath.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            // The bubble is a solid surface. Its window was composited at 0.8 on device, which
            // let the pink page tint it and washed out the text, so the alpha is pinned here
            // rather than left to the platform default.
            alpha = 1f
        }

        val added = runCatching { windowManager.addView(windowView, layoutParams) }.isSuccess
        if (!added) {
            owner.destroy()
            return false
        }
        root = windowView
        params = layoutParams
        lifecycleOwner = owner
        // The bubble is wrap-content and starts hidden, so its real box only exists after the
        // content has been laid out. Re-anchor then, otherwise the first frame sits at the
        // estimated width.
        windowView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            anchor?.let { position(it) }
        }
        return true
    }

    private fun position(panelRect: OverlayRect) {
        val view = root ?: return
        val layoutParams = params ?: return
        anchor = panelRect
        val screen = screenSize(context)
        // Measured lazily: the bubble is wrap-content, so its box is only known after a layout
        // pass. Until then the prototype's max width is a good estimate.
        val hintW = view.width.takeIf { it > 0 } ?: context.dp(HINT_MAX_WIDTH_DP)
        val hintH = view.height.takeIf { it > 0 } ?: context.dp(HINT_ESTIMATED_HEIGHT_DP)
        val rect = OverlayGeometry.dragHintRect(
            panelX = panelRect.x,
            panelWidth = panelRect.width,
            panelTop = panelRect.y,
            screenW = screen.x,
            hintW = hintW,
            hintH = hintH,
            gap = context.dp(HINT_GAP_DP),
        )
        layoutParams.x = rect.x
        layoutParams.y = rect.y
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    private companion object {
        /** `.drag-hint` fade is `opacity .2s`. */
        const val HINT_FADE_OUT_MS = 220L
        /** `.drag-hint { max-width: 250px }`. */
        const val HINT_MAX_WIDTH_DP = 250f
        /**
         * Bubble (9dp padding + 19.5dp line = 37.5dp) plus the 8.5dp the tail reaches past it,
         * before the first layout pass has measured the real box.
         */
        const val HINT_ESTIMATED_HEIGHT_DP = 46f
        /**
         * Separation between the window's bottom and the panel's top edge. The prototype's tail
         * tip lands exactly on `.panel { top: 120px }`, and this window's own height already ends
         * at that tip, so nothing is left over.
         */
        const val HINT_GAP_DP = 0f
    }
}
