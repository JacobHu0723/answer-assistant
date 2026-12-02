package com.jacob.answerassistant.overlay

import android.app.AppOpsManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.capture.CaptureBlocker
import com.jacob.answerassistant.capture.CaptureService
import com.jacob.answerassistant.capture.CaptureSessionHolder
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsSource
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
    private val captureSessionHolder: CaptureSessionHolder,
    @ApplicationScope private val scope: CoroutineScope,
) : CaptureBlocker {

    private class Actions(
        val onCapture: () -> Unit,
        val onExit: () -> Unit,
        val onOpenSettings: () -> Unit,
    )

    private val mainHandler = Handler(Looper.getMainLooper())

    private var actions = Actions({}, {}, {})

    private var pill: ControlPillWindow? = null
    private var panel: AnswerPanelWindow? = null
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

    @Volatile
    private var modelName: String = FALLBACK_MODEL_NAME

    /** App-wide dark flag shared with the app theme and the renderer (R57). */
    @Volatile
    private var darkTheme: Boolean = isSystemDark(context)

    /** Whether settings currently say to follow the system theme (R57). */
    @Volatile
    private var followSystemTheme: Boolean = false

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
                        renderPanel()
                    }
                }
            }
            if (!captureSessionHolder.running.value) return
            mainHandler.post {
                pill?.reanchor()
                panel?.reanchor()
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
    }

    /** Opens the answer panel, or restores it when it is minimized. */
    fun showAnswerPanel() = onMain {
        localError = null
        openPanel()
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
        openPanel()
    }

    private fun openPanel() {
        val existing = panel
        if (existing != null) {
            // show() cancels an in-flight animated dismissal and restores a minimized panel.
            existing.show(panelUiState())
            // hidePanel() stops the observers when a dismissal starts, so a reopen during the
            // exit must start them again. Calling it while they run is a no-op.
            startObservers()
            return
        }
        sessionState = sessionManager.state.value
        answerSessionId = (sessionState as? SessionState.Streaming)?.sessionId
        lastAnswer = (sessionState as? SessionState.Streaming)?.answer?.takeIf { it.isNotEmpty() }
        val window = AnswerPanelWindow(context = context, callbacks = panelCallbacks())
        panel = window
        window.show(panelUiState())
        if (hiddenForCapture) window.setHidden(true)
        bringPillAbovePanel()
        startObservers()
    }

    /** Collapses the answer panel into its edge handle. */
    fun minimizePanel() = onMain {
        panel?.minimize()
    }

    /**
     * Closes the answer panel with its normal exit animation while keeping the pill (and the
     * capture session) available. Used when the displayed session is stopped or deleted.
     */
    fun dismissPanel() = onMain { hidePanel() }

    /** Removes both windows and stops observing the session. */
    fun removeAll() = onMain {
        stateJob?.cancel()
        stateJob = null
        settingsJob?.cancel()
        settingsJob = null
        pill?.remove()
        pill = null
        panel?.remove()
        panel = null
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
        }
    }

    private fun createPill(): ControlPillWindow = ControlPillWindow(
        context = context,
        darkTheme = darkTheme,
        onCapture = { actions.onCapture() },
        onExit = {
            actions.onExit()
            removeAll()
        },
    )

    /**
     * Same-type overlay windows stack in add order, so a newly added panel would cover the pill.
     * Re-add the pill at its current position to keep it on top (Spec §8.1).
     */
    private fun bringPillAbovePanel() {
        val current = pill ?: return
        val x = current.windowX
        val y = current.windowY
        current.remove()
        val replacement = createPill()
        pill = replacement
        replacement.show(initialX = x, initialY = y)
        if (hiddenForCapture) replacement.setHidden(true)
    }

    private fun hideWindows(): Boolean {
        hiddenForCapture = true
        // Re-verify on every capture: a repeated hide returns the earlier confirmation, and a
        // window added while hidden updates it. One unconfirmed window makes the whole hide fail.
        val pillHidden = pill?.setHidden(true) ?: true
        val panelHidden = panel?.setHidden(true) ?: true
        hideConfirmed = pillHidden && panelHidden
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
        if (settingsJob == null) {
            settingsJob = scope.launch {
                settingsSource.settings.collect { settings ->
                    modelName = ProviderPresets.all
                        .firstOrNull { it.id == settings.defaultProviderId }
                        ?.name
                        ?: FALLBACK_MODEL_NAME
                    followSystemTheme = settings.followSystemTheme
                    darkTheme = resolvePanelDarkTheme(settings, isSystemDark(context))
                    // The pill uses the same resolved flag as the panel, including when the
                    // user stops following the system theme (T16 Minor 5).
                    mainHandler.post {
                        pill?.setDarkTheme(darkTheme)
                        renderPanel()
                    }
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

    private fun panelUiState() =
        PanelUiState(sessionState, lastAnswer, modelName, localError, darkTheme)

    private fun isSystemDark(context: Context): Boolean =
        isSystemDark(context.resources.configuration)

    private fun isSystemDark(config: Configuration): Boolean =
        config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun closePanel() {
        sessionManager.closePanel()
        hidePanel()
    }

    /**
     * Closes the panel with the 240ms exit animation and clears the controller only once the
     * window is gone (Spec §12.5). A capture during the exit reopens the same window through
     * [openPanel], which cancels the animation, so this callback does not run then.
     */
    private fun hidePanel() {
        stateJob?.cancel()
        stateJob = null
        settingsJob?.cancel()
        settingsJob = null
        val window = panel
        if (window == null) {
            clearPanelState()
            return
        }
        window.dismiss {
            // A reopen during the exit keeps the same window and cancels this callback; only a
            // dismissal that really completed may clear the panel and its state.
            if (panel === window) {
                panel = null
                clearPanelState()
            }
        }
    }

    /** Forgets the displayed answer once the panel window is gone. */
    private fun clearPanelState() {
        lastAnswer = null
        localError = null
        sessionState = SessionState.Idle
    }

    private fun copyAnswer() {
        val text = lastAnswer
            ?: (sessionState as? SessionState.Streaming)?.answer?.takeIf { it.isNotEmpty() }
            ?: return
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(CLIP_LABEL, text))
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
        onCopy = { copyAnswer() },
        onRetry = { retryPanelRequest() },
        onClose = { closePanel() },
        onOpenSettings = { actions.onOpenSettings() },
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

    private companion object {
        const val FALLBACK_MODEL_NAME = "自定义"
        const val CLIP_LABEL = "answer"
    }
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
