package com.jacob.answerassistant.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.view.Gravity
import android.view.View
import android.view.ViewPropertyAnimator
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.overlay.ui.AnswerPanelContent
import com.jacob.answerassistant.overlay.ui.MinimizedPanelHandle
import com.jacob.answerassistant.session.SessionState
import kotlin.math.roundToInt

/** Everything the answer panel renders, pushed in by [OverlayController]. */
data class PanelUiState(
    val session: SessionState = SessionState.Idle,
    val lastAnswer: String? = null,
    val modelName: String = "自定义",
    /** Capture failure shown instead of the session state until the next capture (R36). */
    val localError: String? = null,
    /** App-wide dark flag resolved from settings, shared with the app's theme (R57). */
    val darkTheme: Boolean = false,
    /**
     * Bumped by [AnswerPanelWindow.flashEdgeHighlight] after a successful capture; the content
     * animates a 180ms accent border whenever it changes (Spec §8.1, §12.5).
     */
    val flashToken: Int = 0,
)

/**
 * The answer panel window and its 44dp minimized handle.
 *
 * The window is `TYPE_APPLICATION_OVERLAY` and non-focusable until the user touches the input
 * row; then `FLAG_NOT_FOCUSABLE` is cleared and `SOFT_INPUT_ADJUST_RESIZE` lets the IME push the
 * panel up (R31). Dragging the header moves the window; releasing within 24dp of the left, right
 * or bottom edge collapses it into the edge handle, and tapping the handle restores the previous
 * vertical position (R33).
 */
class AnswerPanelWindow(
    private val context: Context,
    private val callbacks: Callbacks,
) {

    /** Panel actions; the window handles minimize and handle taps itself. */
    data class Callbacks(
        val onSend: (String) -> Unit = {},
        val onStop: () -> Unit = {},
        val onCopy: () -> Unit = {},
        val onRetry: () -> Unit = {},
        val onClose: () -> Unit = {},
        val onOpenSettings: () -> Unit = {},
    )

    private val windowManager = context.getSystemService(WindowManager::class.java)

    private val panelState = mutableStateOf(PanelUiState())
    private val minimizedState = mutableStateOf(false)

    private var root: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var params: WindowManager.LayoutParams? = null

    /** In-flight entrance animation on the window root, cancelled by dismissal or removal. */
    private var enterAnimator: ViewPropertyAnimator? = null

    /** In-flight exit animation on the window root, cancelled when the panel is reopened. */
    private var exitAnimator: ViewPropertyAnimator? = null

    /** True while the exit animation runs; the window is removed when it ends. */
    private var dismissing = false

    /**
     * Identifies the current exit animation. Bumped whenever the exit is cancelled or the window
     * is torn down, so a stale `withEndAction` cannot complete a dismissal that no longer exists.
     */
    private var dismissalToken = 0
    private var dismissCallback: (() -> Unit)? = null

    private val flashTokens = FlashTokenCounter()

    /**
     * Token the content has already flashed. Kept on the window (not in the composition) so
     * restoring a minimized panel does not replay the highlight of an earlier capture.
     */
    private val lastFlashedToken = mutableIntStateOf(0)

    private var attached = false
    private var hidden = false

    /**
     * True once the framework confirmed the last hide. `updateViewLayout` can fail and leave the
     * panel on screen, so a capture must not treat the local INVISIBLE write as proof (R32).
     */
    private var hiddenConfirmed = false
    private var inputFocusable = false
    private var lastPanelY = 0
    private val locationOnScreen = IntArray(2)

    /** Screen the current layout was computed for, used to preserve the bottom inset on rotation. */
    private var lastScreen: Point? = null

    /** Edge the panel was minimized to, so rotation keeps the handle on the same side. */
    private var minimizedOnLeft = false

    /** Window content origin in screen pixels, including any system-bar inset. */
    private fun contentOrigin(): Offset {
        val view = root ?: return Offset.Zero
        view.getLocationOnScreen(locationOnScreen)
        return Offset(locationOnScreen[0].toFloat(), locationOnScreen[1].toFloat())
    }

    private val panelWidth: Int
        get() = OverlayGeometry.panelWidth(
            screenW = screenSize(context).x,
            horizontalMargin = context.dp(PANEL_HORIZONTAL_MARGIN_DP),
        )
    private val panelHeight: Int
        get() = OverlayGeometry.panelHeight(
            screenH = screenSize(context).y,
            fraction = PANEL_HEIGHT_FRACTION,
        )

    fun show(initial: PanelUiState = PanelUiState()) {
        // Reopening during the exit animation must win: cancel the exit, restore the view and
        // continue as an ordinary attached panel instead of finishing the dismissal.
        cancelDismissal()
        if (attached) {
            render(initial)
            restore()
            return
        }
        panelState.value = initial.copy(flashToken = flashTokens.token)
        val screen = screenSize(context)
        lastScreen = screen
        val width = panelWidth
        val height = panelHeight
        lastPanelY = screen.y - height - context.dp(PANEL_BOTTOM_MARGIN_DP)

        val layoutParams = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = context.dp(PANEL_HORIZONTAL_MARGIN_DP / 2f)
            y = lastPanelY
        }

        val owner = OverlayLifecycleOwner()
        val dragInterceptor = OverlayDragInterceptor(
            slopPx = context.dp(DRAG_SLOP_DP).toFloat(),
            canStart = { _, y ->
                !minimizedState.value && y <= context.dp(HEADER_DRAG_HEIGHT_DP)
            },
            onDown = { _, y ->
                if (!minimizedState.value &&
                    y >= rootHeight() - context.dp(INPUT_TOUCH_ZONE_DP)
                ) {
                    activateInputFocus()
                } else {
                    deactivateInputFocus()
                }
            },
            onDrag = { dx, dy -> moveBy(dx, dy) },
            onDragEnd = { x, y -> endDragAt(x, y) },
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
                AnswerTheme(darkTheme = panelState.value.darkTheme) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (minimizedState.value) {
                            MinimizedPanelHandle(onOpen = { restore() })
                        } else {
                            AnswerPanelContent(
                                state = panelState.value.session,
                                modelName = panelState.value.modelName,
                                onSend = callbacks.onSend,
                                onStop = callbacks.onStop,
                                onCopy = callbacks.onCopy,
                                onRetry = callbacks.onRetry,
                                onMinimize = { minimize() },
                                onClose = callbacks.onClose,
                                lastAnswer = panelState.value.lastAnswer,
                                localError = panelState.value.localError,
                                onOpenSettings = callbacks.onOpenSettings,
                                flashToken = panelState.value.flashToken,
                                lastFlashedToken = lastFlashedToken.intValue,
                                onFlashShown = { lastFlashedToken.intValue = it },
                                onInputFocusChanged = { focused ->
                                    if (focused) activateInputFocus() else deactivateInputFocus()
                                },
                                dark = panelState.value.darkTheme,
                            )
                        }
                    }
                }
            }
        }
        windowView.dragInterceptor = dragInterceptor

        val added = runCatching { windowManager.addView(windowView, layoutParams) }.isSuccess
        if (!added) {
            owner.destroy()
            return
        }
        root = windowView
        params = layoutParams
        lifecycleOwner = owner
        attached = true
        hidden = false
        hiddenConfirmed = false
        minimizedState.value = false
        playEntrance(windowView)
    }

    /**
     * Pushes the latest session, answer and model name into the composition. Main thread only.
     *
     * The flash token is owned by the window, so a render never resets a pending highlight.
     */
    fun render(ui: PanelUiState) {
        panelState.value = ui.copy(flashToken = flashTokens.token)
    }

    /**
     * Bumps the capture-highlight token, so the content flashes its 180ms accent border. While
     * the panel is minimized there is no border to flash, so the bump is skipped entirely and a
     * later restore does not replay it (Spec §8.1).
     */
    fun flashEdgeHighlight() {
        if (minimizedState.value) return
        panelState.value = panelState.value.copy(flashToken = flashTokens.bump())
    }

    /** Collapses the panel into its 44dp edge handle, keeping [lastPanelY] for restore. */
    fun minimize() {
        if (!attached || minimizedState.value) return
        minimizedState.value = true
        val layoutParams = params ?: return
        val screen = screenSize(context)
        val view = root ?: return
        lastPanelY = layoutParams.y
        val handleSize = context.dp(HANDLE_SIZE_DP)
        val onLeftHalf = layoutParams.x + layoutParams.width / 2 < screen.x / 2
        minimizedOnLeft = onLeftHalf
        deactivateInputFocus()
        layoutParams.width = handleSize
        layoutParams.height = handleSize
        layoutParams.x = if (onLeftHalf) 0 else screen.x - handleSize
        layoutParams.y = lastPanelY.coerceIn(
            context.dp(EDGE_INSET_DP),
            (screen.y - handleSize - context.dp(EDGE_INSET_DP)).coerceAtLeast(context.dp(EDGE_INSET_DP)),
        )
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    /** Restores the panel at the vertical position it had before minimizing. */
    fun restore() {
        if (!attached || !minimizedState.value) return
        minimizedState.value = false
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        lastScreen = screen
        val height = panelHeight
        layoutParams.width = panelWidth
        layoutParams.height = height
        layoutParams.x = context.dp(PANEL_HORIZONTAL_MARGIN_DP / 2f)
        layoutParams.y = lastPanelY.coerceIn(0, (screen.y - height).coerceAtLeast(0))
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    /**
     * Re-anchors the panel or its handle after a configuration change (Spec §14, I6). Geometry
     * only: the window, its composition and the running stream are left untouched, and a window
     * hidden for capture stays hidden.
     */
    fun reanchor() {
        if (!attached || dismissing) return
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        if (screen.x <= 0 || screen.y <= 0) return
        val previous = lastScreen ?: screen

        val rect = if (minimizedState.value) {
            OverlayGeometry.minimizedHandle(
                onLeftEdge = minimizedOnLeft,
                lastPanelY = lastPanelY,
                screenW = screen.x,
                screenH = screen.y,
                handleSize = context.dp(HANDLE_SIZE_DP),
                edgeInset = context.dp(EDGE_INSET_DP),
            )
        } else {
            OverlayGeometry.reanchoredPanel(
                x = layoutParams.x,
                y = layoutParams.y,
                previousHeight = layoutParams.height,
                previousScreenH = previous.y,
                screenW = screen.x,
                screenH = screen.y,
                horizontalMargin = context.dp(PANEL_HORIZONTAL_MARGIN_DP),
                fraction = PANEL_HEIGHT_FRACTION,
            ).also { lastPanelY = it.y }
        }
        layoutParams.x = rect.x
        layoutParams.y = rect.y
        layoutParams.width = rect.width
        layoutParams.height = rect.height
        lastScreen = screen
        runCatching { windowManager.updateViewLayout(view, layoutParams) }
    }

    /**
     * Animates the panel out and removes it when the 240ms exit ends (Spec §12.5). When the
     * window is not attached the callback runs immediately. Calling [show] during the exit
     * cancels it, restores the view and keeps the window attached.
     */
    fun dismiss(onDismissed: () -> Unit = {}) {
        if (!attached) {
            onDismissed()
            return
        }
        if (dismissing) {
            // A second close keeps the single exit animation; the newest callback completes it.
            dismissCallback = onDismissed
            return
        }
        val view = root
        if (view == null) {
            onDismissed()
            return
        }
        cancelEntryAnimation()
        val reducedMotion = !ValueAnimator.areAnimatorsEnabled()
        dismissing = true
        dismissCallback = onDismissed
        val token = ++dismissalToken
        val endScale = PanelMotion.exitScale(reducedMotion)
        val animator = view.animate()
            .alpha(0f)
            .scaleX(endScale)
            .scaleY(endScale)
            .setDuration(PanelMotion.EnterExitDurationMs.toLong())
            .setInterpolator(PanelMotion.viewInterpolator())
            .withEndAction { completeDismissal(token) }
        exitAnimator = animator
        animator.start()
    }

    /**
     * Removes the window immediately and disposes its composition. Cancels any entrance or exit
     * animation; idempotent and never throws.
     */
    fun remove() {
        // Invalidate any pending exit end action before cancelling it: cancelling an animator
        // may run its end action synchronously.
        dismissing = false
        dismissalToken += 1
        dismissCallback = null
        cancelAnimations()
        deactivateInputFocus()
        hideIme()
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
        inputFocusable = false
        minimizedState.value = false
    }

    private fun playEntrance(view: View) {
        val reducedMotion = !ValueAnimator.areAnimatorsEnabled()
        val startScale = PanelMotion.enterScale(reducedMotion)
        view.alpha = 0f
        view.scaleX = startScale
        view.scaleY = startScale
        val animator = view.animate()
            .alpha(1f)
            .scaleX(PanelMotion.FullScale)
            .scaleY(PanelMotion.FullScale)
            .setDuration(PanelMotion.EnterExitDurationMs.toLong())
            .setInterpolator(PanelMotion.viewInterpolator())
        enterAnimator = animator
        animator.start()
    }

    private fun completeDismissal(token: Int) {
        if (token != dismissalToken || !dismissing) return
        val callback = dismissCallback
        dismissing = false
        dismissalToken += 1
        dismissCallback = null
        exitAnimator = null
        remove()
        callback?.invoke()
    }

    private fun cancelDismissal() {
        if (!dismissing) return
        // Invalidate before cancelling: cancelling runs the end action synchronously.
        dismissing = false
        dismissalToken += 1
        dismissCallback = null
        val animator = exitAnimator
        exitAnimator = null
        animator?.cancel()
        val view = root ?: return
        view.alpha = PanelMotion.FullScale
        view.scaleX = PanelMotion.FullScale
        view.scaleY = PanelMotion.FullScale
    }

    private fun cancelEntryAnimation() {
        val animator = enterAnimator
        enterAnimator = null
        animator?.cancel()
    }

    private fun cancelAnimations() {
        cancelEntryAnimation()
        exitAnimator?.cancel()
        exitAnimator = null
    }

    /**
     * Hides the panel (or handle) for a screenshot, or restores it exactly (R32).
     *
     * Returns true only when the window is confirmed hidden: it was already hidden after a
     * confirmed hide, it is not attached, or `updateViewLayout` succeeded.
     */
    fun setHidden(hidden: Boolean): Boolean {
        if (this.hidden == hidden) return hiddenConfirmed
        if (!hidden) {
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
     * Makes the window focusable so the IME can attach to the input field, and lets touches
     * outside the panel reach the app underneath (R34, important 2).
     */
    @Suppress("DEPRECATION")
    fun activateInputFocus() {
        if (inputFocusable) return
        inputFocusable = true
        val layoutParams = params ?: return
        if (layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0) return
        layoutParams.flags =
            (layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()) or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        layoutParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        if (attached) {
            root?.let { runCatching { windowManager.updateViewLayout(it, layoutParams) } }
        }
    }

    /**
     * Restores the non-focusable, self-contained window after the input loses focus, the panel is
     * minimized or the panel is closed. Idempotent and never throws.
     */
    fun deactivateInputFocus() {
        if (!inputFocusable) return
        inputFocusable = false
        hideIme()
        val layoutParams = params ?: return
        layoutParams.flags =
            (layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) and
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL.inv()
        if (attached) {
            root?.let { runCatching { windowManager.updateViewLayout(it, layoutParams) } }
        }
    }

    private fun hideIme() {
        val view = root ?: return
        val imm = context.getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun rootHeight(): Int {
        val height = root?.height ?: 0
        return height.takeIf { it > 0 } ?: params?.height ?: panelHeight
    }

    private fun moveBy(dx: Float, dy: Float) {
        if (minimizedState.value) return
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        layoutParams.x = (layoutParams.x + dx).roundToInt()
            .coerceIn(0, (screen.x - layoutParams.width).coerceAtLeast(0))
        layoutParams.y = (layoutParams.y + dy).roundToInt()
            .coerceIn(0, (screen.y - layoutParams.height).coerceAtLeast(0))
        if (attached) {
            runCatching { windowManager.updateViewLayout(view, layoutParams) }
        }
    }

    /**
     * Ends a header drag at the finger's screen position. The panel is nearly screen-wide, so
     * the touch point (not the window box) decides whether the release was near an edge.
     */
    private fun endDragAt(touchX: Float, touchY: Float) {
        if (!attached || minimizedState.value) return
        val screen = screenSize(context)
        val threshold = context.dp(MINIMIZE_THRESHOLD_DP)
        val nearSide = SnapMath.shouldMinimizeAfterDrag(
            x = touchX,
            screenW = screen.x,
            viewW = 0,
            threshold = threshold,
        )
        val nearBottom = SnapMath.isNearBottomEdge(
            y = touchY,
            screenH = screen.y,
            viewH = 0,
            threshold = threshold,
        )
        if (nearSide || nearBottom) {
            minimize()
        }
    }

    @VisibleForTesting
    internal val isMinimized: Boolean
        get() = minimizedState.value

    @VisibleForTesting
    internal val isAttached: Boolean
        get() = attached

    @VisibleForTesting
    internal val isHiddenForCapture: Boolean
        get() = hidden

    /** The capture-highlight token currently pushed into the composition. */
    @VisibleForTesting
    internal val currentFlashToken: Int
        get() = panelState.value.flashToken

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
    internal val windowHeight: Int
        get() = params?.height ?: 0

    @VisibleForTesting
    internal val isFocusableWindow: Boolean
        get() = params?.let {
            it.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0
        } ?: false

    /** True when touches outside the panel are passed to the window underneath. */
    @VisibleForTesting
    internal val passesOutsideTouches: Boolean
        get() = params?.let {
            it.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != 0
        } ?: false

    @VisibleForTesting
    internal val isTouchable: Boolean
        get() = params?.let {
            it.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE == 0
        } ?: false

    @VisibleForTesting
    internal val lastRestoreY: Int
        get() = lastPanelY

    @VisibleForTesting
    internal val contentX: Int
        get() = contentOrigin().x.roundToInt()

    @VisibleForTesting
    internal val contentY: Int
        get() = contentOrigin().y.roundToInt()

    @VisibleForTesting
    internal fun dragBy(dx: Float, dy: Float) = moveBy(dx, dy)

    @VisibleForTesting
    internal fun endDragAtForTest(x: Float, y: Float) = endDragAt(x, y)

    private companion object {
        const val PANEL_HORIZONTAL_MARGIN_DP = 24f
        const val PANEL_BOTTOM_MARGIN_DP = 24f
        const val PANEL_HEIGHT_FRACTION = 0.62f
        const val HANDLE_SIZE_DP = 44f
        const val EDGE_INSET_DP = 8f
        const val DRAG_SLOP_DP = 8f
        const val HEADER_DRAG_HEIGHT_DP = 64f
        const val INPUT_TOUCH_ZONE_DP = 96f
        const val MINIMIZE_THRESHOLD_DP = 24f
    }
}
