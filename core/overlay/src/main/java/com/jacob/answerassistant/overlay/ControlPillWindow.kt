package com.jacob.answerassistant.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.overlay.ui.ControlPillContent
import kotlin.math.roundToInt

/**
 * The floating capture pill: a non-focusable `TYPE_APPLICATION_OVERLAY` capsule that can be
 * dragged anywhere (prototype `initFloatingDrag(pill, pill, {})`).
 *
 * A release that leaves the screen or flings hard enough docks the pill to that edge: it slides
 * out and leaves the shared edge arrow behind (`hideTo`). Any other release rebounds to a 14dp
 * gap on all four sides. Touches shorter than 8dp stay with the Compose buttons.
 */
class ControlPillWindow(
    private val context: Context,
    private val onCapture: () -> Unit,
    private val onExit: () -> Unit,
    darkTheme: Boolean = false,
    /**
     * Called once the pill has slid off screen; [arrowTop] is where the controller's edge arrow
     * belongs so tapping it brings the pill back to the same height.
     */
    private val onDocked: (side: DockSide, arrowTop: Int) -> Unit = { _, _ -> },
) {

    private val windowManager = context.getSystemService(WindowManager::class.java)

    /** Resolved app dark flag, shared with the answer panel (R57). */
    private val pillDarkTheme = mutableStateOf(darkTheme)

    private var root: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var params: WindowManager.LayoutParams? = null
    private var snapAnimator: ValueAnimator? = null

    private var attached = false
    private var hidden = false

    /** True while the pill is docked off its edge and the controller's arrow stands in for it. */
    private var docked = false

    /** Edge the pill is docked to, so the arrow tap and rotation restore the same side. */
    private var dockedSide = DockSide.Right

    /** Top the pill restores to when its arrow is tapped (prototype `hiddenFloat.top`). */
    private var dockedTop = 0

    /**
     * True while the answer panel is open: the pill steps aside (prototype
     * `scanPill.style.display = 'none'`). Independent of [hidden], which is the capture-hide
     * contract, so a capture taken with the panel open cannot bring the pill back.
     */
    private var suppressed = false

    /**
     * True once the framework confirmed the last hide. Tracked separately from [hidden] because
     * mutating the view is not enough: `updateViewLayout` can fail and leave the pill on screen.
     * Reset on restore, removal and re-show, so a stale confirmation can never hide a capture
     * failure.
     */
    private var hiddenConfirmed = false
    private var positioned = false
    private val locationOnScreen = IntArray(2)

    /** Screen the current position was computed for, used to keep the same edge on rotation. */
    private var lastScreen: Point? = null

    @Volatile
    private var presses = 0

    /** Window content origin in screen pixels, including any system-bar inset. */
    private fun contentOrigin(): Offset {
        val view = root ?: return Offset.Zero
        view.getLocationOnScreen(locationOnScreen)
        return Offset(locationOnScreen[0].toFloat(), locationOnScreen[1].toFloat())
    }

    /**
     * Adds the pill window. [initialX]/[initialY] preserve a dragged position when the window
     * is re-added to keep it above the answer panel (same-type overlay windows stack by add order).
     *
     * Returns false when the window manager refuses the add (for example, the overlay permission
     * was revoked), so the caller can stop capture instead of leaving an unusable session.
     */
    fun show(initialX: Int? = null, initialY: Int? = null): Boolean {
        if (attached) return true
        val screen = screenSize(context)
        val margin = context.dp(MARGIN_DP)
        val estimatedWidth = context.dp(PILL_WIDTH_DP)
        val estimatedHeight = context.dp(PILL_HEIGHT_DP)

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initialX ?: (screen.x - estimatedWidth - margin)
            y = initialY ?: (screen.y - estimatedHeight) / 2
        }

        val owner = OverlayLifecycleOwner()
        val dragInterceptor = OverlayDragInterceptor(
            slopPx = context.dp(DRAG_SLOP_DP).toFloat(),
            onDown = { _, _ -> presses++ },
            onDragStart = { animateScale(DRAG_LIFT_SCALE) },
            onDrag = { dx, dy -> moveBy(dx, dy) },
            onDragEnd = { _, _, velocityX ->
                animateScale(1f)
                settleAfterDrag(velocityX)
            },
        )
        val windowView = OverlayComposeView(context)
        // The window root must expose the owners too: the Compose recomposer resolves them by
        // walking up from the root view of the window, not from the ComposeView.
        windowView.setViewTreeLifecycleOwner(owner)
        windowView.setViewTreeSavedStateRegistryOwner(owner)
        windowView.composeView.apply {
            setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
            )
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                AnswerTheme(darkTheme = pillDarkTheme.value) {
                    ControlPillContent(onCapture = onCapture, onExit = onExit)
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
        hidden = false
        hiddenConfirmed = false
        docked = false
        windowView.translationX = 0f
        windowView.alpha = 1f
        lastScreen = screen

        windowView.post {
            if (!positioned) {
                positioned = true
                if (initialX == null) {
                    layoutParams.x = screenSize(context).x - windowView.width - context.dp(MARGIN_DP)
                }
                if (initialY == null) {
                    layoutParams.y = (screenSize(context).y - windowView.height) / 2
                }
                if (initialX == null || initialY == null) {
                    runCatching { windowManager.updateViewLayout(windowView, layoutParams) }
                }
            }
        }
        return true
    }

    /** Updates the resolved app theme without recreating the window. Main thread only. */
    fun setDarkTheme(dark: Boolean) {
        pillDarkTheme.value = dark
    }

    /**
     * Steps the pill aside while the answer panel is open, and brings it back afterwards
     * (prototype `scanPill.style.display`). Independent of [setHidden]: a capture taken while the
     * panel is open must not restore a pill the panel is still hiding.
     */
    fun setSuppressed(suppressed: Boolean) {
        if (this.suppressed == suppressed) return
        this.suppressed = suppressed
        applyVisibility()
    }

    /** GONE collapses the wrap-content window to nothing, unlike INVISIBLE which keeps its box. */
    private fun applyVisibility() {
        val view = root ?: return
        view.visibility = when {
            suppressed -> View.GONE
            hidden || docked -> View.INVISIBLE
            else -> View.VISIBLE
        }
    }

    /** Removes the window and disposes its composition. */
    fun remove() {
        snapAnimator?.cancel()
        snapAnimator = null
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
        docked = false
        positioned = false
        lastScreen = null
    }

    /**
     * Hides the window for a screenshot (INVISIBLE + not touchable) or restores it exactly (R32).
     *
     * Returns true only when the window is confirmed hidden: it was already hidden after a
     * confirmed hide, it is not attached, or `updateViewLayout` succeeded. A failed layout update
     * returns false so the caller can refuse to capture a screen that may still show the pill.
     */
    fun setHidden(hidden: Boolean): Boolean {
        if (this.hidden == hidden) return hiddenConfirmed
        if (!hidden) {
            // Restoring always invalidates the confirmation.
            this.hidden = false
            hiddenConfirmed = false
            val view = root
            if (view == null || !attached) return true
            applyVisibility()
            val layoutParams = params ?: return false
            // A docked pill stays untouchable: it is only back for the screenshot, not for taps.
            if (!docked) {
                layoutParams.flags =
                    layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            return runCatching { windowManager.updateViewLayout(view, layoutParams) }.isSuccess
        }

        this.hidden = true
        val view = root
        if (view == null || !attached) {
            // Nothing is on screen, so the window is trivially hidden.
            hiddenConfirmed = true
            return true
        }
        applyVisibility()
        val layoutParams = params
        if (layoutParams == null) {
            hiddenConfirmed = false
            return false
        }
        layoutParams.flags = layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val confirmed = runCatching { windowManager.updateViewLayout(view, layoutParams) }.isSuccess
        hiddenConfirmed = confirmed
        return confirmed
    }

    /**
     * Re-anchors the pill on a new screen after a configuration change (Spec §14, I6). Geometry
     * only; a pill hidden for capture stays hidden, and a docked pill keeps its edge.
     */
    fun reanchor() {
        if (!attached) return
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        if (screen.x <= 0 || screen.y <= 0) return
        val width = view.width.takeIf { it > 0 } ?: context.dp(PILL_WIDTH_DP)
        val height = view.height.takeIf { it > 0 } ?: context.dp(PILL_HEIGHT_DP)
        snapAnimator?.cancel()
        snapAnimator = null
        if (docked) {
            val rect = OverlayGeometry.dockedRect(
                side = dockedSide,
                top = dockedTop,
                screenW = screen.x,
                screenH = screen.y,
                viewW = width,
                viewH = height,
                gap = context.dp(Tokens.FloatingEdgeGap.value),
            )
            dockedTop = rect.y
            layoutParams.x = rect.x
            layoutParams.y = rect.y
        } else {
            val rect = OverlayGeometry.reanchoredPill(
                x = layoutParams.x,
                y = layoutParams.y,
                previousScreenW = lastScreen?.x ?: screen.x,
                screenW = screen.x,
                screenH = screen.y,
                viewW = width,
                viewH = height,
                margin = context.dp(Tokens.FloatingEdgeGap.value),
            )
            layoutParams.x = rect.x
            layoutParams.y = rect.y
        }
        lastScreen = screen
        // A rotation during a drag re-anchors the pill inside the new display, so the drag-only
        // flag must not survive it.
        layoutParams.flags = OverlayWindowFlags.withNoLimits(layoutParams.flags, enabled = false)
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val layoutParams = params ?: return
        val view = root ?: return
        // Grabbing the pill while its rebound is still running must win: otherwise the animation
        // keeps writing positions under the finger and its end listener drops the flag mid-drag.
        // Cancel before the position changes, so the listener's final layout still sees the old
        // on-screen position rather than a new off-screen one without the flag.
        snapAnimator?.cancel()
        val screen = screenSize(context)
        val width = view.width.takeIf { it > 0 } ?: context.dp(PILL_WIDTH_DP)
        val height = view.height.takeIf { it > 0 } ?: context.dp(PILL_HEIGHT_DP)
        // The prototype lets a dragged window hang 64px off either side and below the bottom, so
        // a release past an edge can be told apart from an ordinary drag.
        val sliver = context.dp(Tokens.FloatingVisibleSliver.value)
        layoutParams.x = OverlayGeometry.clampDragX(
            x = (layoutParams.x + dx).roundToInt(),
            screenW = screen.x,
            viewW = width,
            sliver = sliver,
        )
        layoutParams.y = OverlayGeometry.clampDragY(
            y = (layoutParams.y + dy).roundToInt(),
            screenH = screen.y,
            viewH = height,
            sliver = sliver,
        )
        // The prototype's drag bounds leave part of the pill outside the display; the flag is what
        // lets the WindowManager place the frame there instead of fitting it back on screen.
        layoutParams.flags = OverlayWindowFlags.withNoLimits(layoutParams.flags, enabled = true)
        if (attached) {
            runCatching { windowManager.updateViewLayout(view, layoutParams) }
        }
    }

    /**
     * Settles the pill after a drag (prototype `pointerup`): dock to an edge it was thrown past,
     * otherwise rebound to a 14dp gap on all four sides.
     */
    private fun settleAfterDrag(velocityX: Float) {
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        val width = view.width.takeIf { it > 0 } ?: context.dp(PILL_WIDTH_DP)
        val height = view.height.takeIf { it > 0 } ?: context.dp(PILL_HEIGHT_DP)
        val gap = context.dp(Tokens.FloatingEdgeGap.value)
        val side = OverlayGeometry.dockSideAfterDrag(
            center = layoutParams.x + width / 2f,
            screenW = screen.x,
            velocityX = velocityX,
        )
        if (side != null) {
            dockTo(side)
            return
        }
        val rect = OverlayGeometry.snapWithinScreen(
            x = layoutParams.x,
            y = layoutParams.y,
            screenW = screen.x,
            screenH = screen.y,
            viewW = width,
            viewH = height,
            gap = gap,
        )
        animateTo(rect.x, rect.y)
    }

    /**
     * Slides the pill out toward [side] and reports where the edge arrow belongs (prototype
     * `hideTo`: 220ms, then the arrow appears). The window stays attached, hidden, so the arrow
     * can bring it straight back.
     */
    private fun dockTo(side: DockSide) {
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        val width = view.width.takeIf { it > 0 } ?: context.dp(PILL_WIDTH_DP)
        val height = view.height.takeIf { it > 0 } ?: context.dp(PILL_HEIGHT_DP)
        val rect = OverlayGeometry.dockedRect(
            side = side,
            top = layoutParams.y,
            screenW = screen.x,
            screenH = screen.y,
            viewW = width,
            viewH = height,
            gap = context.dp(Tokens.FloatingEdgeGap.value),
        )
        // The pill has no `arrowOffset`: the arrow is centred on it (`top + h/2 - 29`).
        val arrowTop = OverlayGeometry.edgeArrowTop(
            windowTop = rect.y,
            offset = height / 2 - context.dp(Tokens.EdgeArrowHeight.value) / 2,
            screenH = screen.y,
            arrowH = context.dp(Tokens.EdgeArrowHeight.value),
        )
        docked = true
        dockedSide = side
        dockedTop = rect.y
        layoutParams.x = rect.x
        layoutParams.y = rect.y
        // Back inside the display; the drag-only flag must not outlive the drag.
        layoutParams.flags = OverlayWindowFlags.withNoLimits(layoutParams.flags, enabled = false)
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Tokens.DockDurationMs.toLong()
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val fraction = animator.animatedFraction
                val exit = if (side == DockSide.Left) -DOCK_SLIDE_FRACTION else DOCK_SLIDE_FRACTION
                view.translationX = view.width * exit * fraction
                view.alpha = 1f - fraction
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        snapAnimator = null
                        view.translationX = 0f
                        view.alpha = 1f
                        // Stay attached but untouchable: the arrow is the only way back.
                        view.visibility = View.INVISIBLE
                        layoutParams.flags =
                            layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        if (attached) {
                            runCatching { windowManager.updateViewLayout(view, layoutParams) }
                        }
                        if (docked) onDocked(dockedSide, arrowTop)
                    }
                },
            )
            start()
        }
    }

    /**
     * Brings a docked pill back (prototype `restoreHiddenFloat`): it reappears at its docked
     * position and slides in from the same edge.
     */
    fun undock() {
        if (!attached || !docked) return
        val layoutParams = params ?: return
        val view = root ?: return
        docked = false
        snapAnimator?.cancel()
        snapAnimator = null
        view.translationX = 0f
        view.alpha = 1f
        view.visibility = View.VISIBLE
        layoutParams.flags =
            layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
        val start = if (dockedSide == DockSide.Left) -DOCK_SLIDE_FRACTION else DOCK_SLIDE_FRACTION
        view.translationX = view.width * start
        view.alpha = 0f
        view.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(Tokens.DockDurationMs.toLong())
            .start()
    }

    /** Animates the pill to ([x], [y]) with the prototype's `.snapping` 220ms ease-out. */
    private fun animateTo(x: Int, y: Int) {
        val layoutParams = params ?: return
        val view = root ?: return
        val startX = layoutParams.x
        val startY = layoutParams.y
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SNAP_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val fraction = animator.animatedFraction
                layoutParams.x = (startX + (x - startX) * fraction).roundToInt()
                layoutParams.y = (startY + (y - startY) * fraction).roundToInt()
                if (attached) {
                    runCatching { windowManager.updateViewLayout(view, layoutParams) }
                }
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        snapAnimator = null
                        // Settled back inside the screen: drop the drag-only flag (see moveBy).
                        layoutParams.flags = OverlayWindowFlags.withNoLimits(
                            layoutParams.flags,
                            enabled = false,
                        )
                        if (attached) {
                            runCatching { windowManager.updateViewLayout(view, layoutParams) }
                        }
                    }
                },
            )
            start()
        }
    }

    private fun animateScale(target: Float) {
        root?.animate()
            ?.scaleX(target)
            ?.scaleY(target)
            ?.setDuration(PRESENCE_DURATION_MS)
            ?.start()
    }

    @VisibleForTesting
    internal val isAttached: Boolean
        get() = attached

    @VisibleForTesting
    internal val isHiddenForCapture: Boolean
        get() = hidden

    @VisibleForTesting
    internal val isViewVisible: Boolean
        get() = root?.visibility == View.VISIBLE

    @VisibleForTesting
    internal val isContentLaidOut: Boolean
        get() {
            val view = root ?: return false
            val origin = contentOrigin()
            return view.isAttachedToWindow && view.width > 0 && view.height > 0 &&
                origin.x > 0f && origin.y > 0f
        }

    /** Number of pointer presses the window content has observed. */
    @VisibleForTesting
    internal val observedPresses: Int
        get() = presses

    @VisibleForTesting
    internal val windowX: Int
        get() = params?.x ?: 0

    @VisibleForTesting
    internal val windowY: Int
        get() = params?.y ?: 0

    @VisibleForTesting
    internal val windowWidth: Int
        get() = root?.width?.takeIf { it > 0 } ?: context.dp(PILL_WIDTH_DP)

    @VisibleForTesting
    internal val windowHeight: Int
        get() = root?.height?.takeIf { it > 0 } ?: context.dp(PILL_HEIGHT_DP)

    @VisibleForTesting
    internal val isTouchable: Boolean
        get() = params?.let {
            it.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE == 0
        } ?: false

    /** True while the window may be laid out outside the display, i.e. during a drag. */
    @VisibleForTesting
    internal val hasNoLimitsFlag: Boolean
        get() = params?.let {
            it.flags and WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS != 0
        } ?: false

    /** Simulates the drag deltas the interceptor would apply, for device verification. */
    @VisibleForTesting
    internal val contentX: Int
        get() = contentOrigin().x.roundToInt()

    @VisibleForTesting
    internal val contentY: Int
        get() = contentOrigin().y.roundToInt()

    @VisibleForTesting
    internal fun dragBy(dx: Float, dy: Float) = moveBy(dx, dy)

    /** Simulates a drag release at [velocityX] px/ms, including docking, for device verification. */
    @VisibleForTesting
    internal fun endDrag(velocityX: Float = 0f) = settleAfterDrag(velocityX)

    @VisibleForTesting
    internal val isDocked: Boolean
        get() = docked

    @VisibleForTesting
    internal val dockedEdge: DockSide
        get() = dockedSide

    private companion object {
        const val DRAG_SLOP_DP = 8f
        const val MARGIN_DP = 12f

        /** `.scan-pill`: 7dp padding + 46dp + 8dp gap + 46dp + 7dp padding = 114dp. */
        const val PILL_WIDTH_DP = 114f

        /** 7dp padding + 46dp button + 7dp padding = 60dp. */
        const val PILL_HEIGHT_DP = 60f
        const val SNAP_DURATION_MS = 220L
        const val PRESENCE_DURATION_MS = 120L
        const val DRAG_LIFT_SCALE = 1.02f

        /** `.scan-pill.docking-left { transform: translateX(-140%) }`. */
        const val DOCK_SLIDE_FRACTION = 1.4f
    }
}
