package com.jacob.answerassistant.overlay

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.designsystem.theme.Tokens
import com.jacob.answerassistant.overlay.ui.AnswerPanelContent
import com.jacob.answerassistant.session.SessionState
import kotlin.math.roundToInt

/** Everything the answer panel renders, pushed in by [OverlayController]. */
data class PanelUiState(
    val session: SessionState = SessionState.Idle,
    val lastAnswer: String? = null,
    /** Capture failure shown instead of the session state until the next capture (R36). */
    val localError: String? = null,
    /** App-wide dark flag resolved from settings, shared with the app's theme (R57). */
    val darkTheme: Boolean = false,
    /** Mirrors the 快速模式 setting in the header (prototype `.overlay-mode`). */
    val quickMode: Boolean = true,
    /**
     * Bumped by [AnswerPanelWindow.flashEdgeHighlight] after a successful capture; the content
     * animates a 180ms accent border whenever it changes (Spec §8.1, §12.5).
     */
    val flashToken: Int = 0,
)

/**
 * The answer panel window (prototype `.panel`).
 *
 * The window is `TYPE_APPLICATION_OVERLAY` and non-focusable until the user touches the input
 * row; then `FLAG_NOT_FOCUSABLE` is cleared and `SOFT_INPUT_ADJUST_RESIZE` lets the IME push the
 * panel up (R31). Dragging the header moves the window (`initFloatingDrag`); a release past an
 * edge, or a fast fling toward one, slides the panel out and leaves the shared edge arrow behind
 * (`hideTo`). Any other release rebounds to a 14dp gap on all four sides. The arrow brings the
 * panel back at the height it docked at (`restoreHiddenFloat`).
 */
class AnswerPanelWindow(
    private val context: Context,
    private val callbacks: Callbacks,
    /**
     * Called with true whenever the panel is on screen as a panel, and false when it is docked
     * behind its edge arrow. The controller uses it to step the control pill aside (prototype
     * `scanPill.style.display = 'none'`).
     */
    private val onPanelVisibleChanged: (Boolean) -> Unit = {},
    /**
     * Called when the one-shot drag hint has to go away early (drag start, collapse, close). The
     * bubble lives in its own window owned by the controller, so the panel only reports the moment.
     */
    private val onDragHintDismissed: () -> Unit = {},
    /**
     * Called once the panel has slid off screen; [arrowTop] is where the controller's edge arrow
     * belongs (the panel's `arrowOffset` of 110dp below its top).
     */
    private val onDocked: (side: DockSide, arrowTop: Int) -> Unit = { _, _ -> },
) {

    /** Panel actions; the window handles docking and arrow taps itself. */
    data class Callbacks(
        val onSend: (String) -> Unit = {},
        val onStop: () -> Unit = {},
        val onCapture: () -> Unit = {},
        val onRetry: () -> Unit = {},
        val onClose: () -> Unit = {},
        val onOpenSettings: () -> Unit = {},
        /** Asked to flip 快速模式 from the header chip. */
        val onToggleQuickMode: () -> Unit = {},
    )

    private val panelState = mutableStateOf(PanelUiState())

    /**
     * Hosts the panel. A Dialog gives the WebView the DecorView Chromium needs to run its floating
     * ActionMode inside an overlay window; a bare `addView` window has none and selection collapses.
     */
    private var dialog: PanelDialog? = null

    /** Bumped when a press outside the composer must blur it. */
    private val clearInputFocus = mutableIntStateOf(0)

    /** Bumped when the page must drop its text selection. */
    private val clearSelection = mutableIntStateOf(0)

    /** The focus reason before the last [syncWindowFocus], to detect leaving the selection. */
    private var lastFocusReason = PanelFocusState.Reason.NONE

    /** True while the composer's text field holds focus; the IME reason follows it. */
    @Volatile
    private var composerFocused = false

    /** Measured composer top in content pixels, reported by the composition (0 = unknown). */
    @Volatile
    private var composerTopPx = 0f

    /** Measured top of the error action row in content pixels (0 = row not shown). */
    @Volatile
    private var errorActionsTopPx = 0f

    /** The mode chip rectangle in content pixels, reported by the composition (null = absent). */
    @Volatile
    private var modeChipBounds: Rect? = null

    private var root: View? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var params: WindowManager.LayoutParams? = null

    /** In-flight entrance animation on the window root, cancelled by dismissal or removal. */
    private var enterAnimator: ViewPropertyAnimator? = null

    /** In-flight exit animation on the window root, cancelled when the panel is reopened. */
    private var exitAnimator: ViewPropertyAnimator? = null

    /** In-flight dock slide or rebound, cancelled by dismissal, undock and removal. */
    private var dockAnimator: ValueAnimator? = null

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
     * restoring a docked panel does not replay the highlight of an earlier capture.
     */
    private val lastFlashedToken = mutableIntStateOf(0)

    private var attached = false
    private var hidden = false

    /**
     * True once the framework confirmed the last hide. `updateViewLayout` can fail and leave the
     * panel on screen, so a capture must not treat the local INVISIBLE write as proof (R32).
     */
    private var hiddenConfirmed = false

    /** Why the window is temporarily focusable, if it is: the IME or a text selection. */
    private val focusState = PanelFocusState()
    private var lastPanelY = 0
    private val locationOnScreen = IntArray(2)

    /**
     * True while the controller's drag-hint window is on screen. The panel does not draw the
     * bubble itself; it only knows when a drag or a collapse must take it down early.
     */
    private var dragHintShowing = false

    /** Edge the panel is docked to, so rotation and the arrow tap keep the same side. */
    private var dockedSide = DockSide.Left

    /** Top the panel restores to when its arrow is tapped (prototype `hiddenFloat.top`). */
    private var dockedTop = 0

    /** True while the panel is off screen behind its edge arrow. */
    private var docked = false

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
            referenceHeight = referenceHeightPx,
        )

    /** The prototype's 526dp reference panel height in pixels. */
    private val referenceHeightPx: Int
        get() = context.dp(Tokens.PanelReferenceHeight.value)

    fun show(initial: PanelUiState = PanelUiState()) {
        // Reopening during the exit animation must win: cancel the exit, restore the view and
        // continue as an ordinary attached panel instead of finishing the dismissal.
        cancelDismissal()
        if (attached) {
            render(initial)
            undock()
            return
        }
        panelState.value = initial.copy(flashToken = flashTokens.token)
        val screen = screenSize(context)
        val panelW = panelWidth
        val panelH = panelHeight
        // The prototype pins `.panel` to `top: 120px`, so the panel hangs from a fixed top inset
        // rather than a bottom gap.
        lastPanelY = OverlayGeometry.clampY(
            y = context.dp(Tokens.PanelTopMargin.value),
            screenH = screen.y,
            height = panelH,
        )

        val owner = OverlayLifecycleOwner()
        val dragInterceptor = OverlayDragInterceptor(
            slopPx = context.dp(DRAG_SLOP_DP).toFloat(),
            // A press that starts on the mode chip is a tap on a button, not a drag: the chip is
            // the one header control inside the drag band, so it has to be excluded by measurement.
            canStart = { x, y ->
                y <= context.dp(HEADER_DRAG_HEIGHT_DP) &&
                    modeChipBounds?.contains(Offset(x, y)) != true
            },
            onDown = { _, y ->
                // The prototype hides the drag hint the moment a drag starts, so the user is
                // never reading it while the panel moves under their finger.
                dismissDragHint()
                when (
                    panelTouchZone(
                        y = y,
                        heightPx = rootHeight(),
                        headerPx = context.dp(HEADER_DRAG_HEIGHT_DP),
                        inputZonePx = context.dp(INPUT_TOUCH_ZONE_DP),
                        inputTopPx = composerTopPx,
                        errorActionsTopPx = errorActionsTopPx,
                    )
                ) {
                    PanelTouchZone.HEADER -> {
                        clearInputFocus.intValue += 1
                        focusState.onHeaderDown()
                    }
                    PanelTouchZone.BODY -> {
                        val ui = panelState.value
                        if (panelHasSelectableAnswer(ui.session, ui.lastAnswer, ui.localError)) {
                            clearInputFocus.intValue += 1
                            focusState.onBodyDown()
                        } else {
                            // Empty / error bodies have no text to select, so they must not
                            // steal focus from the app underneath.
                            focusState.onHeaderDown()
                        }
                    }
                    PanelTouchZone.INPUT -> focusState.onInputDown()
                }
                syncWindowFocus()
            },
            onDrag = { dx, dy -> moveBy(dx, dy) },
            onDragEnd = { _, _, velocityX -> settleAfterDrag(velocityX) },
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
                    AnswerPanelContent(
                        state = panelState.value.session,
                        quickMode = panelState.value.quickMode,
                        onSend = callbacks.onSend,
                        onStop = callbacks.onStop,
                        onCapture = callbacks.onCapture,
                        onRetry = callbacks.onRetry,
                        onClose = callbacks.onClose,
                        lastAnswer = panelState.value.lastAnswer,
                        localError = panelState.value.localError,
                        onOpenSettings = callbacks.onOpenSettings,
                        flashToken = panelState.value.flashToken,
                        lastFlashedToken = lastFlashedToken.intValue,
                        onFlashShown = { lastFlashedToken.intValue = it },
                        onInputFocusChanged = { focused ->
                            composerFocused = focused
                            focusState.onInputFocus(focused)
                            syncWindowFocus()
                        },
                        clearInputFocusToken = clearInputFocus.intValue,
                        onSelectionChanged = { has ->
                            focusState.onSelectionChanged(has)
                            syncWindowFocus()
                        },
                        clearSelectionToken = clearSelection.intValue,
                        onComposerTopChanged = { composerTopPx = it },
                        onErrorActionsTopChanged = { errorActionsTopPx = it },
                        onToggleQuickMode = callbacks.onToggleQuickMode,
                        onModeChipBoundsChanged = { modeChipBounds = it },
                        dark = panelState.value.darkTheme,
                    )
                }
            }
        }
        windowView.dragInterceptor = dragInterceptor

        val dialog = PanelDialog(context).apply {
            setCancelable(false)
            setCanceledOnTouchOutside(false)
            setContentView(windowView)
            onOutsideTouch = { releaseFocus() }
            onBack = { releaseFocus() }
        }
        val dialogWindow = dialog.window
        if (dialogWindow == null) {
            owner.destroy()
            return
        }
        dialogWindow.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        dialogWindow.setGravity(Gravity.TOP or Gravity.START)
        dialogWindow.setFormat(PixelFormat.TRANSLUCENT)
        dialogWindow.setBackgroundDrawableResource(android.R.color.transparent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // No decor insets: the panel content must start exactly at the window frame origin.
            dialogWindow.setDecorFitsSystemWindows(false)
        }
        dialogWindow.attributes = dialogWindow.attributes.apply {
            width = panelW
            height = panelH
            x = context.dp(PANEL_HORIZONTAL_MARGIN_DP / 2f)
            y = lastPanelY
            // x/y stay screen-relative exactly like the previous addView window; only a drag may
            // leave the display, through FLAG_LAYOUT_NO_LIMITS (OverlayWindowFlags).
            flags = flags or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
        }

        val added = runCatching { dialog.show() }.isSuccess
        if (!added) {
            owner.destroy()
            return
        }
        root = windowView
        // Window.attributes is the live object the window actually holds; the object assigned
        // above is only copied into it. Every later write goes through applyLayout().
        params = dialogWindow.attributes
        this.dialog = dialog
        lifecycleOwner = owner
        attached = true
        hidden = false
        hiddenConfirmed = false
        docked = false
        windowView.translationX = 0f
        windowView.alpha = 1f
        onPanelVisibleChanged(true)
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
     * the panel is docked behind its arrow there is no border to flash, so the bump is skipped
     * entirely and a later restore does not replay it (Spec §8.1).
     */
    fun flashEdgeHighlight() {
        if (docked) return
        panelState.value = panelState.value.copy(flashToken = flashTokens.bump())
    }

    /**
     * Drops the one-shot drag hint early. The prototype hides it on drag start, collapse and exit
     * (`hideDragHint`), so it never outlives the moment it is useful.
     */
    fun dismissDragHint() {
        if (!dragHintShowing) return
        dragHintShowing = false
        onDragHintDismissed()
    }

    /** Tells the panel that the hint bubble is on screen, so a drag or collapse can drop it. */
    fun markDragHintShown() {
        dragHintShowing = true
    }

    /**
     * Docks the panel to the nearer edge and leaves the edge arrow behind (prototype `hideTo`).
     * Used by the controller when it wants the panel out of the way without closing the session.
     */
    fun dock(side: DockSide? = null) {
        if (!attached || docked) return
        val layoutParams = params ?: return
        val screen = screenSize(context)
        val chosen = side ?: if (layoutParams.x + layoutParams.width / 2 < screen.x / 2) {
            DockSide.Left
        } else {
            DockSide.Right
        }
        dockTo(chosen)
    }

    /**
     * Brings a docked panel back (prototype `restoreHiddenFloat`): it reappears at its docked
     * position and slides in from the same edge. A no-op for a panel that is not docked.
     */
    fun undock() {
        if (!attached || !docked) return
        val layoutParams = params ?: return
        val view = root ?: return
        docked = false
        dockAnimator?.cancel()
        dockAnimator = null
        onPanelVisibleChanged(true)
        view.translationX = 0f
        view.alpha = 1f
        view.visibility = View.VISIBLE
        layoutParams.flags =
            layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        applyLayout()
        val start = if (dockedSide == DockSide.Left) -DOCK_SLIDE_FRACTION else DOCK_SLIDE_FRACTION
        view.translationX = view.width * start
        view.alpha = 0f
        view.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(Tokens.DockDurationMs.toLong())
            .start()
    }

    /**
     * Settles the panel after a header drag (prototype `pointerup`): dock to an edge it was
     * thrown past, otherwise rebound to a 14dp gap on all four sides.
     */
    private fun settleAfterDrag(velocityX: Float) {
        if (!attached || docked) return
        val layoutParams = params ?: return
        val screen = screenSize(context)
        val side = OverlayGeometry.dockSideAfterDrag(
            center = layoutParams.x + layoutParams.width / 2f,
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
            viewW = layoutParams.width,
            viewH = layoutParams.height,
            gap = context.dp(Tokens.FloatingEdgeGap.value),
        )
        lastPanelY = rect.y
        animateTo(rect.x, rect.y)
    }

    /**
     * Slides the panel out toward [side] and reports where the edge arrow belongs. The window
     * stays attached but invisible and untouchable; the arrow is the only way back.
     */
    private fun dockTo(side: DockSide) {
        val layoutParams = params ?: return
        val view = root ?: return
        val screen = screenSize(context)
        val rect = OverlayGeometry.dockedRect(
            side = side,
            top = layoutParams.y,
            screenW = screen.x,
            screenH = screen.y,
            viewW = layoutParams.width,
            viewH = layoutParams.height,
            gap = context.dp(Tokens.FloatingEdgeGap.value),
        )
        // `initFloatingDrag(panel, …, { arrowOffset: 110 })`: the arrow hangs 110dp below the top.
        val arrowTop = OverlayGeometry.edgeArrowTop(
            windowTop = rect.y,
            offset = context.dp(PANEL_ARROW_OFFSET_DP),
            screenH = screen.y,
            arrowH = context.dp(Tokens.EdgeArrowHeight.value),
        )
        docked = true
        dockedSide = side
        dockedTop = rect.y
        lastPanelY = rect.y
        dismissDragHint()
        releaseFocus()
        onPanelVisibleChanged(false)
        layoutParams.x = rect.x
        layoutParams.y = rect.y
        // The window is back inside the display, so the drag-only flag has done its job. Clearing
        // it keeps the system's insets (and the IME's ADJUST_RESIZE) working on the docked panel.
        layoutParams.flags = OverlayWindowFlags.withNoLimits(layoutParams.flags, enabled = false)
        applyLayout()
        cancelEntryAnimation()
        dockAnimator?.cancel()
        dockAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Tokens.DockDurationMs.toLong()
            addUpdateListener { animator ->
                val fraction = animator.animatedFraction
                val exit = if (side == DockSide.Left) -DOCK_SLIDE_FRACTION else DOCK_SLIDE_FRACTION
                view.translationX = view.width * exit * fraction
                view.alpha = 1f - fraction
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        dockAnimator = null
                        view.translationX = 0f
                        view.alpha = 1f
                        view.visibility = View.INVISIBLE
                        layoutParams.flags =
                            layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        if (attached) {
                            applyLayout()
                        }
                        if (docked) onDocked(dockedSide, arrowTop)
                    }
                },
            )
            start()
        }
    }

    /** Animates the panel to ([x], [y]) with the prototype's `.snapping` 220ms ease-out. */
    private fun animateTo(x: Int, y: Int) {
        val layoutParams = params ?: return
        val startX = layoutParams.x
        val startY = layoutParams.y
        dockAnimator?.cancel()
        dockAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Tokens.DockDurationMs.toLong()
            addUpdateListener { animator ->
                val fraction = animator.animatedFraction
                layoutParams.x = (startX + (x - startX) * fraction).roundToInt()
                layoutParams.y = (startY + (y - startY) * fraction).roundToInt()
                if (attached) {
                    applyLayout()
                }
            }
            addListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        dockAnimator = null
                        // Settled back inside the screen: drop the drag-only flag (see moveBy).
                        layoutParams.flags = OverlayWindowFlags.withNoLimits(
                            layoutParams.flags,
                            enabled = false,
                        )
                        if (attached) {
                            applyLayout()
                        }
                    }
                },
            )
            start()
        }
    }

    /**
     * Re-anchors the panel or its docked position after a configuration change (Spec §14, I6).
     * Geometry only: the window, its composition and the running stream are left untouched, and a
     * window hidden for capture stays hidden.
     */
    fun reanchor() {
        if (!attached || dismissing) return
        val layoutParams = params ?: return
        if (root == null) return
        val screen = screenSize(context)
        if (screen.x <= 0 || screen.y <= 0) return
        // A configuration change ends the gesture the focus was taken for.
        releaseFocus()

        val rect = if (docked) {
            OverlayGeometry.dockedRect(
                side = dockedSide,
                top = dockedTop,
                screenW = screen.x,
                screenH = screen.y,
                viewW = layoutParams.width,
                viewH = layoutParams.height,
                gap = context.dp(Tokens.FloatingEdgeGap.value),
            ).also { dockedTop = it.y }
        } else {
            OverlayGeometry.reanchoredPanel(
                x = layoutParams.x,
                y = layoutParams.y,
                screenW = screen.x,
                screenH = screen.y,
                horizontalMargin = context.dp(PANEL_HORIZONTAL_MARGIN_DP),
                fraction = PANEL_HEIGHT_FRACTION,
                referenceHeight = referenceHeightPx,
            ).also { lastPanelY = it.y }
        }
        layoutParams.x = rect.x
        layoutParams.y = rect.y
        layoutParams.width = rect.width
        layoutParams.height = rect.height
        // Re-anchoring always lands inside the new display, so a drag in progress at the moment of
        // the configuration change must not leave the flag behind.
        layoutParams.flags = OverlayWindowFlags.withNoLimits(layoutParams.flags, enabled = false)
        applyLayout()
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
        cancelDockAnimation()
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
        focusState.clear()
        hideIme()
        runCatching { dialog?.dismiss() }
        dialog = null
        lifecycleOwner?.destroy()
        root = null
        lifecycleOwner = null
        params = null
        attached = false
        hidden = false
        hiddenConfirmed = false
        docked = false
        dragHintShowing = false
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

    private fun cancelDockAnimation() {
        val animator = dockAnimator
        dockAnimator = null
        animator?.cancel()
    }

    private fun cancelAnimations() {
        cancelEntryAnimation()
        cancelDockAnimation()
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
            // A docked panel was only hidden for the screenshot: it goes back behind its arrow.
            view.visibility = if (docked) View.INVISIBLE else View.VISIBLE
            val layoutParams = params ?: return false
            if (!docked) {
                layoutParams.flags =
                    layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            }
            return applyLayout()
        }

        this.hidden = true
        val view = root
        if (view == null || !attached) {
            hiddenConfirmed = true
            return true
        }
        // The panel leaves the screen for the screenshot; a focused window would keep the app
        // underneath from getting its touches back.
        releaseFocus()
        view.visibility = View.INVISIBLE
        val layoutParams = params
        if (layoutParams == null) {
            hiddenConfirmed = false
            return false
        }
        layoutParams.flags = layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val confirmed = applyLayout()
        hiddenConfirmed = confirmed
        return confirmed
    }

    /**
     * Applies the window flags the focus state asks for. Focus is a single boolean for the
     * window: the IME and the text selection are two reasons for it, never two windows.
     * ADJUST_RESIZE is only on while the composer holds the focus, so the panel never stays
     * shrunk when the selection reason takes over.
     */
    private fun syncWindowFocus() {
        val layoutParams = params ?: return
        if (lastFocusReason == PanelFocusState.Reason.SELECTION &&
            focusState.reason != PanelFocusState.Reason.SELECTION
        ) {
            // Releasing the selection's window focus must also drop the page selection, or the
            // renderer keeps holding back streamed text forever.
            clearSelection.intValue += 1
        }
        lastFocusReason = focusState.reason
        val ime = focusState.reason == PanelFocusState.Reason.IME
        val focusable = focusState.isFocusable
        val flags = if (focusable) {
            (layoutParams.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()) or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        } else {
            (layoutParams.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) and
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL.inv() and
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH.inv()
        }
        val softInput = if (ime) {
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        } else {
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
        }
        if (flags != layoutParams.flags || softInput != layoutParams.softInputMode) {
            layoutParams.flags = flags
            layoutParams.softInputMode = softInput
            applyLayout()
        }
        if (!ime) hideIme()
    }

    /** Drops every focus reason; used when the panel stops being the user's target. */
    private fun releaseFocus() {
        focusState.clear()
        syncWindowFocus()
    }

    /** Pushes the panel's current frame and flags to the dialog window. */
    private fun applyLayout(): Boolean {
        val window = dialog?.window ?: return false
        val layoutParams = params ?: return false
        return runCatching { window.setAttributes(layoutParams) }.isSuccess
    }

    private fun hideIme() {
        val view = root ?: return
        val token = view.windowToken ?: return
        val imm = context.getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(token, 0)
    }

    private fun rootHeight(): Int {
        val height = root?.height ?: 0
        return height.takeIf { it > 0 } ?: params?.height ?: panelHeight
    }

    private fun moveBy(dx: Float, dy: Float) {
        if (docked) return
        val layoutParams = params ?: return
        if (root == null) return
        // Grabbing the panel while its rebound is still running must win: otherwise the animation
        // keeps writing positions under the finger and its end listener drops the flag mid-drag.
        // Cancel before the position changes, so the listener's final layout still sees the old
        // on-screen position rather than a new off-screen one without the flag.
        dockAnimator?.cancel()
        val screen = screenSize(context)
        // The prototype lets a dragged window hang 64px off either side and below the bottom, so
        // a release past an edge can be told apart from an ordinary drag.
        val sliver = context.dp(Tokens.FloatingVisibleSliver.value)
        layoutParams.x = OverlayGeometry.clampDragX(
            x = (layoutParams.x + dx).roundToInt(),
            screenW = screen.x,
            viewW = layoutParams.width,
            sliver = sliver,
        )
        layoutParams.y = OverlayGeometry.clampDragY(
            y = (layoutParams.y + dy).roundToInt(),
            screenH = screen.y,
            viewH = layoutParams.height,
            sliver = sliver,
        )
        // The prototype's drag bounds deliberately leave part of the window outside the display.
        // Without FLAG_LAYOUT_NO_LIMITS the WindowManager would fit the frame back inside and the
        // window would stop at the edge instead of following the finger off screen.
        layoutParams.flags = OverlayWindowFlags.withNoLimits(layoutParams.flags, enabled = true)
        if (attached) {
            applyLayout()
        }
    }

    @VisibleForTesting
    internal val rootView: View?
        get() = root

    /** The dialog's decor, the view the system delivers ACTION_OUTSIDE to. */
    @VisibleForTesting
    internal val dialogDecorForTest: View?
        get() = dialog?.window?.decorView

    /** True while the composer's text field holds focus. */
    @VisibleForTesting
    internal val isComposerFocused: Boolean
        get() = composerFocused

    /** The composer top the composition last reported, in content pixels (0 = unmeasured). */
    @VisibleForTesting
    internal val composerTopForTest: Float
        get() = composerTopPx

    /** The error action row top the composition last reported (0 = row not shown). */
    @VisibleForTesting
    internal val errorActionsTopForTest: Float
        get() = errorActionsTopPx

    /** The mode chip rectangle in content pixels, as the composition last reported it. */
    @VisibleForTesting
    internal val modeChipBoundsForTest: Rect?
        get() = modeChipBounds

    @Suppress("DEPRECATION")
    @VisibleForTesting
    internal fun pressBackForTest() {
        dialog?.onBackPressed()
    }

    @VisibleForTesting
    internal val isDocked: Boolean
        get() = docked

    @VisibleForTesting
    internal val dockedEdge: DockSide
        get() = dockedSide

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

    /** The window's current screen rectangle, or null while it is not attached. */
    val bounds: OverlayRect?
        get() {
            if (!attached) return null
            val layoutParams = params ?: return null
            return OverlayRect(
                x = layoutParams.x,
                y = layoutParams.y,
                width = layoutParams.width,
                height = layoutParams.height,
            )
        }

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

    /** True when the window asks for ACTION_OUTSIDE for touches beyond its bounds. */
    @VisibleForTesting
    internal val watchesOutsideTouches: Boolean
        get() = params?.let {
            it.flags and WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != 0
        } ?: false

    @VisibleForTesting
    internal val windowSoftInputMode: Int
        get() = params?.softInputMode ?: 0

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

    /** Simulates a header-drag release at [velocityX] px/ms, for device verification. */
    @VisibleForTesting
    internal fun endDragAtForTest(velocityX: Float = 0f) = settleAfterDrag(velocityX)

    private companion object {
        const val PANEL_HORIZONTAL_MARGIN_DP = 24f
        const val PANEL_HEIGHT_FRACTION = 0.62f
        const val DRAG_SLOP_DP = 8f
        const val HEADER_DRAG_HEIGHT_DP = 64f
        const val INPUT_TOUCH_ZONE_DP = 96f

        /** `initFloatingDrag(panel, …, { arrowOffset: 110 })`. */
        const val PANEL_ARROW_OFFSET_DP = 110f

        /** `.panel.docking-left { transform: translateX(-120%) }`. */
        const val DOCK_SLIDE_FRACTION = 1.2f
    }
}
