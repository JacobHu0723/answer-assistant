package com.jacob.answerassistant.overlay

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
import com.jacob.answerassistant.overlay.ui.ControlPillContent
import kotlin.math.roundToInt

/**
 * The floating capture pill: a non-focusable `TYPE_APPLICATION_OVERLAY` capsule that can be
 * dragged anywhere and snaps to the nearer screen edge on release (Spec §8.1).
 *
 * Touches shorter than 8dp stay with the Compose buttons; longer ones move the window.
 */
class ControlPillWindow(
    private val context: Context,
    private val onCapture: () -> Unit,
    private val onExit: () -> Unit,
    darkTheme: Boolean = false,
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
            onDragEnd = { _, _ ->
                animateScale(1f)
                snapToEdge()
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
            view.visibility = View.VISIBLE
            val layoutParams = params ?: return false
            layoutParams.flags =
                layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            return runCatching { windowManager.updateViewLayout(view, layoutParams) }.isSuccess
        }

        this.hidden = true
        val view = root
        if (view == null || !attached) {
            // Nothing is on screen, so the window is trivially hidden.
            hiddenConfirmed = true
            return true
        }
        view.visibility = View.INVISIBLE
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
     * Re-snaps the pill to the nearest edge of a new screen after a configuration change
     * (Spec §14, I6). Geometry only; a pill hidden for capture stays hidden.
     */
    fun reanchor() {
        if (!attached) return
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        if (screen.x <= 0 || screen.y <= 0) return
        val width = view.width.takeIf { it > 0 } ?: context.dp(PILL_WIDTH_DP)
        val height = view.height.takeIf { it > 0 } ?: context.dp(PILL_HEIGHT_DP)
        val rect = OverlayGeometry.reanchoredPill(
            x = layoutParams.x,
            y = layoutParams.y,
            previousScreenW = lastScreen?.x ?: screen.x,
            screenW = screen.x,
            screenH = screen.y,
            viewW = width,
            viewH = height,
            margin = context.dp(MARGIN_DP),
        )
        snapAnimator?.cancel()
        snapAnimator = null
        layoutParams.x = rect.x
        layoutParams.y = rect.y
        lastScreen = screen
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    private fun moveBy(dx: Float, dy: Float) {
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        val width = view.width.takeIf { it > 0 } ?: context.dp(PILL_WIDTH_DP)
        val height = view.height.takeIf { it > 0 } ?: context.dp(PILL_HEIGHT_DP)
        layoutParams.x = (layoutParams.x + dx).roundToInt()
            .coerceIn(0, (screen.x - width).coerceAtLeast(0))
        layoutParams.y = (layoutParams.y + dy).roundToInt()
            .coerceIn(0, (screen.y - height).coerceAtLeast(0))
        if (attached) {
            runCatching { windowManager.updateViewLayout(view, layoutParams) }
        }
    }

    private fun snapToEdge() {
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        val width = view.width.takeIf { it > 0 } ?: context.dp(PILL_WIDTH_DP)
        val height = view.height.takeIf { it > 0 } ?: context.dp(PILL_HEIGHT_DP)
        val target = SnapMath.snapToEdge(
            x = layoutParams.x.toFloat(),
            y = layoutParams.y.toFloat(),
            screenW = screen.x,
            screenH = screen.y,
            viewW = width,
            viewH = height,
            margin = context.dp(MARGIN_DP),
        )
        val startX = layoutParams.x
        val startY = layoutParams.y
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SNAP_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val fraction = animator.animatedFraction
                layoutParams.x = (startX + (target.x - startX) * fraction).roundToInt()
                layoutParams.y = (startY + (target.y - startY) * fraction).roundToInt()
                if (attached) {
                    runCatching { windowManager.updateViewLayout(view, layoutParams) }
                }
            }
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

    /** Simulates the drag deltas the interceptor would apply, for device verification. */
    @VisibleForTesting
    internal val contentX: Int
        get() = contentOrigin().x.roundToInt()

    @VisibleForTesting
    internal val contentY: Int
        get() = contentOrigin().y.roundToInt()

    @VisibleForTesting
    internal fun dragBy(dx: Float, dy: Float) = moveBy(dx, dy)

    /** Simulates a drag release, including edge snapping, for device verification. */
    @VisibleForTesting
    internal fun endDrag() = snapToEdge()

    private companion object {
        const val DRAG_SLOP_DP = 8f
        const val MARGIN_DP = 12f
        const val PILL_WIDTH_DP = 112f
        const val PILL_HEIGHT_DP = 56f
        const val SNAP_DURATION_MS = 150L
        const val PRESENCE_DURATION_MS = 120L
        const val DRAG_LIFT_SCALE = 1.02f
    }
}
