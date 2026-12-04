package com.jacob.answerassistant.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.overlay.ui.EdgeArrowContent
import kotlin.math.roundToInt

/**
 * The prototype's `.edge-arrow` window: the tab a docked floating window leaves behind.
 *
 * A tap slides the window back (prototype `restoreHiddenFloat`); dragging it vertically moves the
 * docking point, and pulling it inward stretches the tab from 42dp toward 98dp. Releasing past
 * `EdgeArrowExpandThreshold` expands the window instead of springing back (`initArrowDrag`).
 *
 * Only one arrow is ever on screen: the pill and the panel each dock to their own edge, but the
 * pill is suppressed while the panel is open, so the controller can reuse a single window.
 */
class EdgeArrowWindow(
    private val context: Context,
    darkTheme: Boolean = false,
    /** Called when the user taps the arrow or pulls it far enough inward to expand. */
    private val onExpand: () -> Unit,
) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val arrowDarkTheme = mutableStateOf(darkTheme)
    private val widthState = mutableStateOf(Tokens.EdgeArrowWidth)
    private val sideState = mutableStateOf(DockSide.Left)

    private var root: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var params: WindowManager.LayoutParams? = null
    private var animator: ValueAnimator? = null

    private var attached = false

    /** True while the arrow is the one on screen, i.e. between [show] and the end of [hide]. */
    private var showing = false

    private var side = DockSide.Left
    private var top = 0

    /** True while the arrow is hidden for a screenshot, independent of its own slide-out. */
    private var hidden = false

    /** True once the framework confirmed the last capture hide (R32). */
    private var hiddenConfirmed = false

    /** Inward travel of the current arrow drag, in px; reset on every press. */
    private var inwardPx = 0f

    private val baseWidthPx: Int
        get() = context.dp(Tokens.EdgeArrowWidth.value)

    private val maxStretchPx: Int
        get() = context.dp(Tokens.EdgeArrowStretchMax.value)

    private val expandThresholdPx: Int
        get() = context.dp(Tokens.EdgeArrowExpandThreshold.value)

    /** Shows the arrow flush with [side] at [top] (screen pixels), animating it in. */
    fun show(side: DockSide, top: Int) {
        this.side = side
        this.top = top
        hidden = false
        hiddenConfirmed = false
        if (!attached) {
            if (!attach()) return
        }
        sideState.value = side
        widthState.value = Tokens.EdgeArrowWidth
        showing = true
        val screen = screenSize(context)
        val layoutParams = params ?: return
        val rect = OverlayGeometry.edgeArrowRect(
            side = side,
            top = clampTop(top),
            screenW = screen.x,
            width = baseWidthPx,
            height = context.dp(Tokens.EdgeArrowHeight.value),
        )
        layoutParams.x = rect.x
        layoutParams.y = rect.y
        layoutParams.width = rect.width
        layoutParams.height = rect.height
        applyVisibility()
        runCatching { windowManager.updateViewLayout(root ?: return, layoutParams) }
        slideIn()
    }

    /** Re-themes an open arrow so a light/dark flip does not leave it out of step. */
    fun setDarkTheme(dark: Boolean) {
        arrowDarkTheme.value = dark
    }

    /** Hides the arrow with the prototype's 220ms slide-out. Safe when it is not showing. */
    fun hide() {
        if (!attached || !showing) return
        showing = false
        val view = root ?: return
        val layoutParams = params ?: return
        animator?.cancel()
        val startX = view.translationX
        val endX = if (side == DockSide.Left) -view.width * ARROW_SLIDE_FRACTION else view.width * ARROW_SLIDE_FRACTION
        val startAlpha = view.alpha
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Tokens.DockDurationMs.toLong()
            addUpdateListener { animator ->
                val fraction = animator.animatedFraction
                view.translationX = startX + (endX - startX) * fraction
                view.alpha = startAlpha * (1f - fraction)
            }
            addListener(
                object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        animator = null
                        view.translationX = 0f
                        view.alpha = 1f
                        // Keep the window attached: a later dock reuses it without a re-add.
                        view.visibility = View.INVISIBLE
                        layoutParams.flags =
                            layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        if (attached) {
                            runCatching { windowManager.updateViewLayout(view, layoutParams) }
                        }
                    }
                },
            )
            start()
        }
    }

    /** Re-anchors the arrow after a configuration change; a no-op while it is hidden. */
    fun reanchor() {
        if (!attached) return
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        top = clampTop(top)
        val rect = OverlayGeometry.edgeArrowRect(
            side = side,
            top = top,
            screenW = screen.x,
            width = baseWidthPx,
            height = context.dp(Tokens.EdgeArrowHeight.value),
        )
        layoutParams.x = rect.x
        layoutParams.y = rect.y
        layoutParams.width = rect.width
        layoutParams.height = rect.height
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    /**
     * Hides the arrow for a screenshot (INVISIBLE + not touchable) or restores it exactly (R32).
     *
     * The hide is immediate rather than the 220ms slide: the arrow is part of the overlay chrome
     * and must not appear in the captured frame. Returns true when the window is confirmed hidden.
     */
    fun setHidden(hidden: Boolean): Boolean {
        if (this.hidden == hidden) return hiddenConfirmed
        this.hidden = hidden
        hiddenConfirmed = false
        val view = root
        val layoutParams = params
        if (view == null || !attached || layoutParams == null) {
            hiddenConfirmed = true
            return true
        }
        animator?.cancel()
        animator = null
        view.translationX = 0f
        view.alpha = 1f
        // Restoring only brings the arrow back if it was really on screen: a hidden-for-capture
        // arrow that was never showing (no dock, or already dismissed) stays out of the way.
        view.visibility = if (!hidden && showing) View.VISIBLE else View.INVISIBLE
        layoutParams.flags = if (!hidden && showing) {
            layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        } else {
            layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        val confirmed = runCatching { windowManager.updateViewLayout(view, layoutParams) }.isSuccess
        hiddenConfirmed = confirmed
        return confirmed
    }

    /** Detaches the window and disposes its composition. Idempotent. */
    fun remove() {
        animator?.cancel()
        animator = null
        val view = root
        if (view != null) {
            runCatching { windowManager.removeView(view) }
        }
        lifecycleOwner?.destroy()
        root = null
        lifecycleOwner = null
        params = null
        attached = false
        hidden = false
        hiddenConfirmed = false
        inwardPx = 0f
    }

    private fun attach(): Boolean {
        val screen = screenSize(context)
        val owner = OverlayLifecycleOwner()
        val layoutParams = WindowManager.LayoutParams(
            baseWidthPx,
            context.dp(Tokens.EdgeArrowHeight.value),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = clampTop(top)
        }

        val dragInterceptor = OverlayDragInterceptor(
            slopPx = context.dp(DRAG_SLOP_DP).toFloat(),
            onDown = { _, _ -> inwardPx = 0f },
            onDragStart = {},
            onDrag = { dx, dy -> dragBy(dx, dy) },
            onDragEnd = { _, _, _ -> endDrag() },
        )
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
                AnswerTheme(darkTheme = arrowDarkTheme.value) {
                    EdgeArrowContent(
                        side = sideState.value,
                        width = widthState.value,
                        onExpand = { onExpand() },
                    )
                }
            }
        }
        windowView.dragInterceptor = dragInterceptor

        val added = runCatching { windowManager.addView(windowView, layoutParams) }.isSuccess
        if (!added) {
            owner.destroy()
            return false
        }
        root = windowView
        params = layoutParams
        lifecycleOwner = owner
        attached = true
        return true
    }

    /** Applies one drag delta: vertical repositioning plus the inward stretch. */
    private fun dragBy(dx: Float, dy: Float) {
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        top = OverlayGeometry.clampDragY(
            y = (layoutParams.y + dy).roundToInt(),
            screenH = screen.y,
            viewH = context.dp(Tokens.EdgeArrowHeight.value),
            sliver = context.dp(Tokens.EdgeArrowHeight.value),
        )
        layoutParams.y = top
        // Inward is positive toward the middle of the screen: right for a left-edge arrow.
        val direction = if (side == DockSide.Left) 1f else -1f
        inwardPx = (inwardPx + dx * direction).coerceAtLeast(0f)
        val width = OverlayGeometry.stretchedArrowWidth(
            baseWidth = baseWidthPx,
            inward = inwardPx,
            maxStretch = maxStretchPx,
        )
        layoutParams.width = width
        layoutParams.x = if (side == DockSide.Left) 0 else screen.x - width
        widthState.value = (width / context.resources.displayMetrics.density).dp
        if (attached) {
            runCatching { windowManager.updateViewLayout(view, layoutParams) }
        }
    }

    private fun endDrag() {
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        if (OverlayGeometry.arrowExpands(inwardPx, expandThresholdPx)) {
            inwardPx = 0f
            onExpand()
            return
        }
        // Not pulled far enough: the tab springs back to its base width (prototype
        // `arrow.style.width = ''`), keeping the vertical position it was dragged to.
        inwardPx = 0f
        layoutParams.width = baseWidthPx
        layoutParams.x = if (side == DockSide.Left) 0 else screen.x - baseWidthPx
        widthState.value = Tokens.EdgeArrowWidth
        if (attached) {
            runCatching { windowManager.updateViewLayout(view, layoutParams) }
        }
    }

    private fun slideIn() {
        val view = root ?: return
        animator?.cancel()
        view.alpha = 0f
        view.translationX = if (side == DockSide.Left) -view.width * ARROW_SLIDE_FRACTION else view.width * ARROW_SLIDE_FRACTION
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Tokens.DockDurationMs.toLong()
            addUpdateListener { animator ->
                val fraction = animator.animatedFraction
                view.alpha = fraction
                view.translationX = view.translationX * (1f - fraction)
            }
            addListener(
                object : android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        animator = null
                        view.translationX = 0f
                        view.alpha = 1f
                    }
                },
            )
            start()
        }
    }

    private fun applyVisibility() {
        val view = root ?: return
        view.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        view.alpha = 1f
        view.translationX = 0f
        val layoutParams = params ?: return
        layoutParams.flags = if (hidden) {
            layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
    }

    private fun clampTop(top: Int): Int {
        val screen = screenSize(context)
        return top.coerceIn(0, (screen.y - context.dp(Tokens.EdgeArrowHeight.value)).coerceAtLeast(0))
    }

    @VisibleForTesting
    internal val isAttached: Boolean
        get() = attached

    @VisibleForTesting
    internal val windowX: Int
        get() = params?.x ?: 0

    @VisibleForTesting
    internal val windowY: Int
        get() = params?.y ?: 0

    @VisibleForTesting
    internal val windowWidth: Int
        get() = params?.width ?: 0

    @VisibleForTesting
    internal val dockedTop: Int
        get() = top

    private companion object {
        const val DRAG_SLOP_DP = 8f

        /** `.edge-arrow { transform: translateX(±110%) }` while it is docked away. */
        const val ARROW_SLIDE_FRACTION = 1.1f
    }
}
