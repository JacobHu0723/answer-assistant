package com.jacob.answerassistant.overlay

import android.app.AppOpsManager
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.annotation.VisibleForTesting
import com.jacob.answerassistant.capture.CaptureBlocker
import com.jacob.answerassistant.capture.CaptureService
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.data.onboarding.DragHintSeenStore
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsSource
import com.jacob.answerassistant.data.settings.SettingsWriter
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.SessionState
import com.jacob.answerassistant.session.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Owns the two overlay windows and implements [CaptureBlocker].
 *
 * Callbacks for capture, exit and settings are supplied by Task 10 through [setActions]; the
 * overlay never depends on `CaptureController`, which would close a Hilt cycle through
 * [CaptureBlocker] (R29).
 *
 * The controller keeps the last non-empty streaming answer so the panel can keep rendering it
 * after the session becomes [SessionState.Idle] (R30). Window work always runs on the main thread.
 */
@Singleton
class OverlayController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionManager: SessionManager,
    private val settingsSource: SettingsSource,
    private val settingsWriter: SettingsWriter,
    private val captureSessionHolder: CaptureSessionHolder,
    @ApplicationScope private val scope: CoroutineScope,
    dragHintSeenStore: DragHintSeenStore,
) : CaptureBlocker {

    private class Actions(
        val onCapture: () -> Unit,
        val onExit: () -> Unit,
        val onOpenSettings: () -> Unit,
    )

    private val mainHandler = Handler(Looper.getMainLooper())

    private var actions = Actions({}, {}, {})

    /** Which floating window a docked edge arrow stands in for (prototype `hiddenFloat`). */
    private enum class DockTarget { Pill, Panel }

    private var pill: ControlPillWindow? = null
    private var panel: AnswerPanelWindow? = null
    private var dragHint: DragHintWindow? = null

    /**
     * The single `.edge-arrow` tab. The pill and the panel each dock to their own edge, but they
     * are never on screen together, so one window is enough (prototype `initFloatingDrags`).
     */
    private var edgeArrow: EdgeArrowWindow? = null

    /** The window currently hidden behind [edgeArrow], or null when nothing is docked. */
    private var dockedTarget: DockTarget? = null
    private var stateJob: Job? = null
    private var settingsJob: Job? = null

    @Volatile
    private var sessionState: SessionState = SessionState.Idle

    @Volatile
    private var lastAnswer: String? = null

    /** Capture failure rendered instead of the session state until the next capture (R36). */
    @Volatile
    private var localError: String? = null

    /** Session whose answer is currently held in [lastAnswer]. */
    @Volatile
    private var answerSessionId: String? = null

    /** App-wide dark flag shared with the app theme and the renderer (R57). */
    @Volatile
    private var darkTheme: Boolean = isSystemDark(context)

    /** Whether settings currently say to follow the system theme (R57). */
    @Volatile
    private var followSystemTheme: Boolean = false

    /** Mirrors the 快速模式 setting in the panel header (prototype `.overlay-mode`). */
    @Volatile
    private var quickMode: Boolean = true

    /**
     * The last quick-mode write-back, chained by [toggleQuickMode] so writes land in tap order.
     * Only touched from the main thread, which is where every chip tap arrives.
     */
    private var quickModeWriteJob: Job? = null

    /**
     * The 按住顶部拖动 hint is an onboarding affordance: once per installation, on the first
     * panel that really opens. The latch is persisted, so stopping a capture session (which
     * resets every in-memory field in [removeAll]) cannot bring the bubble back.
     */
    private val dragHintGate = DragHintGate(dragHintSeenStore)

    /**
     * App-scoped configuration observer. It re-themes an open panel when the system light/dark
     * choice follows the system, and re-anchors both windows on every configuration change while
     * capture is alive so rotation cannot leave the panel off-screen or the pill unsnapped
     * (Spec §14, I6). The stream is never restarted.
     */
    private val configurationCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            if (followSystemTheme) {
                val systemDark = isSystemDark(newConfig)
                if (systemDark != darkTheme) {
                    darkTheme = systemDark
                    mainHandler.post {
                        pill?.setDarkTheme(darkTheme)
                        dragHint?.setDarkTheme(darkTheme)
                        edgeArrow?.setDarkTheme(darkTheme)
                        renderPanel()
                    }
                }
            }
            if (!captureSessionHolder.running.value) return
            mainHandler.post {
                pill?.reanchor()
                panel?.reanchor()
                edgeArrow?.reanchor()
                // The bubble hangs off the panel's top edge, so it has to follow the panel.
                panel?.bounds?.let { dragHint?.reposition(it) }
            }
        }

        override fun onLowMemory() = Unit
    }

    private var hiddenForCapture = false

    /** Confirmation carried across repeated hides; cleared whenever a window is restored. */
    private var hideConfirmed = false

    private val _overlayPermissionLost = MutableStateFlow(false)

    /**
     * True after the user revokes "display over other apps" during a capture session. The launch
     * screen consumes this to explain why capturing stopped and to ask for re-authorization.
     */
    val overlayPermissionLost: StateFlow<Boolean> = _overlayPermissionLost.asStateFlow()

    /**
     * App-scoped watcher for the overlay app-op. Without it a mid-session revocation leaves the
     * projection and foreground service running with no usable pill (Spec §14).
     */
    private val overlayOpListener = object : AppOpsManager.OnOpChangedListener {
        override fun onOpChanged(op: String?, packageName: String?) {
            if (op != AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW) return
            mainHandler.post { handleOverlayPermissionChanged() }
        }
    }

    init {
        context.registerComponentCallbacks(configurationCallbacks)
        context.getSystemService(AppOpsManager::class.java)?.startWatchingMode(
            AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
            context.packageName,
            overlayOpListener,
        )
        // Settings feed the theme, the model name and 快速模式 of every overlay window, so they
        // are collected for the controller's whole life. Starting this with the panel left the
        // pill stuck in the old theme once the panel was closed (found on device).
        startSettingsObserver()
        // Process-scoped: stopping the service from the notification (or a projection revoke)
        // must also end the model request and persist its partial answer, even when no Activity
        // is alive to observe the holder.
        scope.launch {
            var wasRunning = captureSessionHolder.running.value
            captureSessionHolder.running.collect { running ->
                if (wasRunning && !running) {
                    sessionManager.exitAll()
                    removeAll()
                }
                wasRunning = running
            }
        }
    }

    private fun handleOverlayPermissionChanged() {
        val allowed = Settings.canDrawOverlays(context)
        if (allowed) {
            _overlayPermissionLost.value = false
            return
        }
        if (!shouldStopCaptureForOverlayLoss(allowed, captureSessionHolder.running.value)) return
        _overlayPermissionLost.value = true
        sessionManager.exitAll()
        CaptureService.stop(context)
        removeAll()
    }

    /** Called by the launch screen once it has told the user to re-authorize. */
    fun acknowledgeOverlayPermissionLost() {
        _overlayPermissionLost.value = false
    }

    /** Wires the overlay actions; called once by Task 10 after permission is granted. */
    fun setActions(onCapture: () -> Unit, onExit: () -> Unit, onOpenSettings: () -> Unit) {
        actions = Actions(onCapture, onExit, onOpenSettings)
    }

    /** Shows the capture pill unless it is already on screen. */
    fun showControlPill() = onMain {
        if (pill != null) return@onMain
        val window = createPill()
        if (!window.show()) {
            // A refused add normally means the overlay permission was revoked between the check
            // and the service start. Never leave capture running with no usable control.
            if (!Settings.canDrawOverlays(context)) _overlayPermissionLost.value = true
            sessionManager.exitAll()
            CaptureService.stop(context)
            removeAll()
            return@onMain
        }
        pill = window
        if (hiddenForCapture) window.setHidden(true)
        if (panel != null) window.setSuppressed(true)
    }

    /** Opens the answer panel, or restores it when it is docked behind its edge arrow. */
    fun showAnswerPanel() = onMain {
        localError = null
        openPanel(showDragHint = true)
        // MainActivity calls this only after a good frame, so this is the single capture-success
        // signal: flash the panel edge instead of showing a toast (Spec §8.1, §12.5).
        panel?.flashEdgeHighlight()
    }

    /**
     * Shows the panel with [message] as a capture error: retry runs the capture action again and
     * the settings shortcut opens the model settings (R36).
     */
    fun showError(message: String) = onMain {
        localError = message
        // The prototype only offers the drag hint on the successful expand (expandOverlay), not
        // on an error the user has to read and dismiss.
        openPanel(showDragHint = false)
    }

    private fun openPanel(showDragHint: Boolean) {
        val existing = panel
        if (existing != null) {
            // show() cancels an in-flight animated dismissal and restores a docked panel.
            existing.show(panelUiState())
            // The arrow has done its job once the panel is a panel again.
            clearEdgeArrow()
            // hidePanel() stops the observers when a dismissal starts, so a reopen during the
            // exit must start them again. Calling it while they run is a no-op.
            startObservers()
            return
        }
        sessionState = sessionManager.state.value
        answerSessionId = (sessionState as? SessionState.Streaming)?.sessionId
        lastAnswer = (sessionState as? SessionState.Streaming)?.answer?.takeIf { it.isNotEmpty() }
        val window = AnswerPanelWindow(
            context = context,
            callbacks = panelCallbacks(),
            onPanelVisibleChanged = { visible ->
                // A docked panel keeps the pill suppressed: the edge arrow is the way back, and
                // the prototype leaves `scanPill` at `display: none` until the panel really closes.
                if (visible) hidePillForPanel()
            },
            onDragHintDismissed = { hideDragHint() },
            onDocked = { side, arrowTop -> showEdgeArrow(DockTarget.Panel, side, arrowTop) },
        )
        panel = window
        // The bubble is drawn by its own window, so the panel only needs to know it is up there
        // in order to drop it when a drag starts or the panel collapses.
        window.show(panelUiState())
        if (hiddenForCapture) window.setHidden(true)
        // The hint is a once-per-installation affordance, consumed only when it really appears:
        // a panel opened during a capture is hidden, and a bubble whose window could not be added
        // must not spend the latch either, so the next real open still deserves it.
        if (showDragHint && dragHintGate.shouldOffer(hiddenForCapture)) {
            dragHintGate.markShown(showDragHint(window))
        }
        startObservers()
    }

    /**
     * Shows the 按住顶部拖动 bubble in its own non-touchable window above the panel. The prototype
     * draws it outside the panel's box (`.drag-hint { top: 74px }` against `.panel { top: 120px }`),
     * so it cannot live inside the panel window.
     *
     * @return whether the bubble is actually up, so the caller only spends the once-per-session
     *   latch on a hint the user can see.
     */
    private fun showDragHint(panelWindow: AnswerPanelWindow): Boolean {
        val rect = panelWindow.bounds ?: return false
        val hint = dragHint ?: DragHintWindow(context, darkTheme).also { dragHint = it }
        if (!hint.show(rect)) return false
        panelWindow.markDragHintShown()
        return true
    }

    /**
     * Fades the hint out the way the prototype does (`opacity .2s`). The window object is kept
     * for reuse; it removes its own view once the fade has played. Safe when it was never shown.
     */
    private fun hideDragHint() {
        dragHint?.hide()
    }

    /**
     * The prototype hides the pill while the panel is open (`scanPill.style.display = 'none'`)
     * and brings it back when the panel collapses to its edge handle or closes. The pill is
     * suppressed rather than removed, so a capture taken meanwhile still has a window to hide.
     */
    private fun hidePillForPanel() {
        pill?.setSuppressed(true)
    }

    private fun showPillForPanel() {
        pill?.setSuppressed(false)
    }

    /**
     * Puts the `.edge-arrow` tab on screen for a window that just docked (prototype `hideTo`'s
     * 220ms timeout). Only one window can be docked at a time, so a newer dock replaces the
     * remembered target.
     */
    private fun showEdgeArrow(target: DockTarget, side: DockSide, arrowTop: Int) {
        dockedTarget = target
        val arrow = edgeArrow ?: EdgeArrowWindow(
            context = context,
            darkTheme = darkTheme,
            onExpand = { restoreDockedWindow() },
        ).also { edgeArrow = it }
        arrow.show(side, arrowTop)
    }

    /**
     * Prototype `restoreHiddenFloat`: the arrow slides away and the docked window comes back at the
     * position it docked from.
     */
    private fun restoreDockedWindow() {
        val target = dockedTarget
        dockedTarget = null
        edgeArrow?.hide()
        when (target) {
            DockTarget.Pill -> pill?.undock()
            DockTarget.Panel -> panel?.undock()
            null -> Unit
        }
    }

    /** Takes the arrow down without restoring anything, for when its window is gone. */
    private fun clearEdgeArrow() {
        dockedTarget = null
        edgeArrow?.hide()
    }

    /** Closes the answer panel with its normal exit animation while keeping the pill (and the
     * capture session) available. Used when the displayed session is stopped or deleted.
     */
    fun dismissPanel() = onMain { hidePanel() }

    /** Removes every window. The settings stream keeps running: the controller outlives them. */
    fun removeAll() = onMain {
        stateJob?.cancel()
        stateJob = null
        pill?.remove()
        pill = null
        dragHint?.destroy()
        dragHint = null
        panel?.remove()
        panel = null
        edgeArrow?.remove()
        edgeArrow = null
        dockedTarget = null
        hiddenForCapture = false
        hideConfirmed = false
        lastAnswer = null
        localError = null
        sessionState = SessionState.Idle
    }

    /**
     * Hides both windows while a screenshot is taken. Returns true only when every present window
     * confirmed the hide; a caller must not capture on false (R32). Idempotent and never throws.
     */
    override suspend fun hideForCapture(): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return hideWindows()
        }
        return suspendCancellableCoroutine { continuation ->
            mainHandler.post {
                val hidden = runCatching { hideWindows() }.getOrDefault(false)
                if (continuation.isActive) continuation.resume(hidden)
            }
        }
    }

    /** Restores both windows after the screenshot. Idempotent and never throws (R32). */
    override fun restoreAfterCapture() = onMain {
        runCatching {
            if (!hiddenForCapture) return@onMain
            hiddenForCapture = false
            hideConfirmed = false
            pill?.setHidden(false)
            panel?.setHidden(false)
            edgeArrow?.setHidden(false)
        }
    }

    private fun createPill(): ControlPillWindow = ControlPillWindow(
        context = context,
        darkTheme = darkTheme,
        onCapture = { actions.onCapture() },
        onExit = { exitOverlay() },
        onDocked = { side, arrowTop -> showEdgeArrow(DockTarget.Pill, side, arrowTop) },
    )

    private fun hideWindows(): Boolean {
        hiddenForCapture = true
        // The hint is part of the overlay chrome: a screenshot must not contain it either. The
        // capture hide is immediate rather than a fade, otherwise the bubble would still be on
        // screen when the frame is grabbed. The same goes for the edge arrow a docked window
        // leaves behind: it is on screen while the window it stands for is not.
        dragHint?.remove()
        // Re-verify on every capture: a repeated hide returns the earlier confirmation, and a
        // window added while hidden updates it. One unconfirmed window makes the whole hide fail.
        val pillHidden = pill?.setHidden(true) ?: true
        val panelHidden = panel?.setHidden(true) ?: true
        val arrowHidden = edgeArrow?.setHidden(true) ?: true
        hideConfirmed = pillHidden && panelHidden && arrowHidden
        return hideConfirmed
    }

    private fun startObservers() {
        if (stateJob == null) {
            stateJob = scope.launch {
                sessionManager.state.collect { state ->
                    // A new stream supersedes any capture failure shown in the panel.
                    if (state is SessionState.Streaming) localError = null
                    retainAnswerFor(state)
                    sessionState = state
                    mainHandler.post { renderPanel() }
                }
            }
        }
    }

    /**
     * Collects the settings for the lifetime of the controller, not for the lifetime of the panel.
     *
     * The pill, the drag hint and the edge arrow all paint with the resolved dark flag, and they
     * are on screen while the panel is closed. Tying this stream to [startObservers] left a pill
     * that was already on screen in the old theme after the user switched (found on device).
     */
    private fun startSettingsObserver() {
        if (settingsJob != null) return
        settingsJob = scope.launch {
            settingsSource.settings.collect { settings ->
                followSystemTheme = settings.followSystemTheme
                quickMode = settings.quickMode
                darkTheme = resolvePanelDarkTheme(settings, isSystemDark(context))
                // The pill uses the same resolved flag as the panel, including when the
                // user stops following the system theme (T16 Minor 5).
                mainHandler.post {
                    pill?.setDarkTheme(darkTheme)
                    dragHint?.setDarkTheme(darkTheme)
                    edgeArrow?.setDarkTheme(darkTheme)
                    renderPanel()
                }
            }
        }
    }

    /**
     * Keeps the last non-empty answer of the active session so it survives [SessionState.Idle]
     * (R30). A new session id means a new capture, so the previous session's answer is dropped.
     */
    private fun retainAnswerFor(state: SessionState) {
        when (state) {
            is SessionState.Streaming -> {
                if (state.sessionId != answerSessionId) {
                    answerSessionId = state.sessionId
                    lastAnswer = null
                }
                if (state.answer.isNotEmpty()) {
                    lastAnswer = state.answer
                }
            }

            is SessionState.Error -> {
                if (state.sessionId.isNotEmpty() && state.sessionId != answerSessionId) {
                    answerSessionId = state.sessionId
                    lastAnswer = null
                }
            }

            SessionState.Idle -> Unit
        }
    }

    private fun renderPanel() {
        panel?.render(panelUiState())
    }

    /**
     * The prototype's `toggleQuickMode()`: the panel chip and the settings switch are one control.
     * The local flag flips first so the chip answers the tap immediately; the settings stream then
     * echoes the same value back. Only the next request reads it, so a running stream is untouched.
     *
     * Writes are chained so they land in tap order: the app scope is `Dispatchers.Default`, and
     * two independent launches could persist the first tap's value after the second's, leaving the
     * saved mode the opposite of the chip (a delayed first write was observed to do exactly that).
     */
    private fun toggleQuickMode() {
        val next = !quickMode
        quickMode = next
        renderPanel()
        val previous = quickModeWriteJob
        quickModeWriteJob = scope.launch {
            previous?.join()
            settingsWriter.setQuickMode(next)
        }
    }

    private fun panelUiState() = PanelUiState(
        session = sessionState,
        lastAnswer = lastAnswer,
        localError = localError,
        darkTheme = darkTheme,
        quickMode = quickMode,
    )

    private fun isSystemDark(context: Context): Boolean =
        isSystemDark(context.resources.configuration)

    private fun isSystemDark(config: Configuration): Boolean =
        config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /**
     * The prototype's `exitOverlay()`: 退出 on either the pill or the panel stops capture and
     * removes both windows. On the panel it is not a plain dismissal — falling back to the pill
     * is what the edge-handle collapse is for. `actions.onExit` stops the service and persists a
     * partial answer, so the panel's content is not lost.
     */
    private fun exitOverlay() {
        actions.onExit()
        removeAll()
    }

    /**
     * Closes the panel with the 240ms exit animation and clears the controller only once the
     * window is gone (Spec §12.5). A capture during the exit reopens the same window through
     * [openPanel], which cancels the animation, so this callback does not run then.
     */
    private fun hidePanel() {
        stateJob?.cancel()
        stateJob = null
        hideDragHint()
        // A docked panel is behind the arrow; closing it must take the arrow with it.
        if (dockedTarget == DockTarget.Panel) clearEdgeArrow()
        val window = panel
        if (window == null) {
            clearPanelState()
            showPillForPanel()
            return
        }
        window.dismiss {
            // A reopen during the exit keeps the same window and cancels this callback; only a
            // dismissal that really completed may clear the panel and its state.
            if (panel === window) {
                panel = null
                clearPanelState()
                showPillForPanel()
            }
        }
    }

    /** Forgets the displayed answer once the panel window is gone. */
    private fun clearPanelState() {
        lastAnswer = null
        localError = null
        sessionState = SessionState.Idle
    }

    private fun panelCallbacks() = AnswerPanelWindow.Callbacks(
        onSend = { text ->
            // Feed the panel's own session, never the manager's current id: a history detail
            // screen does not repoint the manager, so the no-arg overload would target the wrong
            // session (R45).
            panelFollowUpSessionId(answerSessionId, sessionState)?.let { sessionId ->
                sessionManager.sendFollowUp(sessionId, text)
            }
        },
        onStop = { sessionManager.stop() },
        onCapture = { actions.onCapture() },
        onRetry = { retryPanelRequest() },
        onClose = { exitOverlay() },
        onOpenSettings = { actions.onOpenSettings() },
        onToggleQuickMode = { toggleQuickMode() },
    )

    /**
     * 重试 is context-aware (T18 review F3): a failed session stream (capture, follow-up or
     * regenerate) is retried as a regenerate over the same session so the question is kept. Only
     * a local capture/config failure, which has no session, starts a new capture. A regenerate
     * that is refused because another stream is running leaves the error visible. When a local
     * error is showing it wins over a stale session error, so 重试 retries the capture (T18 final
     * review G2).
     */
    private fun retryPanelRequest() {
        val sessionId = if (localError != null) {
            null
        } else {
            (sessionState as? SessionState.Error)?.sessionId?.takeIf { it.isNotEmpty() }
        }
        if (sessionId == null) {
            actions.onCapture()
        } else {
            scope.launch { sessionManager.regenerate(sessionId) }
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    @VisibleForTesting
    internal val darkThemeForTest: Boolean
        get() = darkTheme

    @VisibleForTesting
    internal val quickModeForTest: Boolean
        get() = quickMode

    @VisibleForTesting
    internal fun toggleQuickModeForTest() = toggleQuickMode()
}

/**
 * Resolves the panel's dark flag exactly like the app theme (R57): follow the system when
 * selected, otherwise the explicit light/dark choice. Kept pure so the matrix is unit-tested.
 */
internal fun resolvePanelDarkTheme(settings: AppSettings, systemDark: Boolean): Boolean =
    if (settings.followSystemTheme) systemDark else settings.darkTheme

/**
 * A lost overlay permission only has to stop a capture that is actually running. Kept pure so the
 * app-op callback's decision is unit-tested without a device.
 */
internal fun shouldStopCaptureForOverlayLoss(
    canDrawOverlays: Boolean,
    capturing: Boolean,
): Boolean = !canDrawOverlays && capturing

/**
 * Session a panel follow-up must target: the session whose answer the panel is showing. The
 * manager's current session is deliberately not consulted as the primary source, because a
 * history detail screen may be browsing another session (R45).
 */
internal fun panelFollowUpSessionId(answerSessionId: String?, state: SessionState): String? =
    answerSessionId ?: (state as? SessionState.Streaming)?.sessionId
