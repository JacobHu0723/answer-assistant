package com.jacob.answerassistant.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.data.repository.SessionStore
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Backs the session detail screen (R47): the session row, its message list, the live stream
 * state, and follow-up/stop/regenerate actions delegated to the single-owner [SessionManager].
 */
@HiltViewModel
class SessionDetailViewModel @Inject constructor(
    private val sessionStore: SessionStore,
    private val sessionManager: SessionManager,
    private val overlayController: OverlayController,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    /** The session this screen is showing; provided by the `session/{sessionId}` route. */
    val sessionId: String = requireNotNull(savedStateHandle[ARG_SESSION_ID]) {
        "sessionId is required"
    }

    val session: StateFlow<SessionEntity?> = sessionStore.observeSessions()
        .map { sessions -> sessions.firstOrNull { it.id == sessionId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    /** True once the store has emitted at least once, so the screen can tell loading from missing. */
    val isLoaded: StateFlow<Boolean> = sessionStore.observeSessions()
        .map { true }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

    val messages: StateFlow<List<MessageEntity>> = sessionStore.observeMessages(sessionId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The live stream state, used for the streaming indicator and inline errors. */
    val state: StateFlow<SessionState> = sessionManager.state

    private val _actionRejected = MutableStateFlow(false)

    /**
     * True when the manager refused the last follow-up/regenerate because another session is
     * streaming. Surfaced inline so the input never silently discards the action.
     */
    val actionRejected: StateFlow<Boolean> = _actionRejected.asStateFlow()

    /**
     * Turns true once the session row and its screenshot are gone. The navigation host watches it
     * to leave the detail screen, which would otherwise show a deleted session.
     */
    private val _deleted = MutableStateFlow(false)
    val deleted: StateFlow<Boolean> = _deleted.asStateFlow()

    init {
        // The busy message belongs to the competing stream: once it stops, clear it instead of
        // leaving stale text until the user tries another action (T16 Minor 16).
        viewModelScope.launch {
            sessionManager.state.collect { state ->
                if (state !is SessionState.Streaming) {
                    _actionRejected.value = false
                }
            }
        }
    }

    /** Appends a follow-up to this session; the manager rejects it while another stream runs. */
    fun sendFollowUp(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _actionRejected.value = !sessionManager.sendFollowUp(sessionId, trimmed)
        }
    }

    fun stop() {
        sessionManager.stop()
    }

    /**
     * Deletes this session from the detail screen (spec §7.4). The screenshot is removed with
     * the row by [SessionStore.deleteSession]. When this session is the one streaming, its stream
     * is stopped and the overlay panel dismissed first so it cannot keep writing to a deleted
     * row; another session's stream is never touched.
     */
    fun delete() {
        viewModelScope.launch {
            val streamingId = (sessionManager.state.value as? SessionState.Streaming)?.sessionId
            if (streamingId == sessionId) {
                sessionManager.stop()
                overlayController.dismissPanel()
            }
            sessionStore.deleteSession(sessionId)
            _deleted.value = true
        }
    }

    /** Re-streams the last answer, replacing it in place (Spec §4.1). */
    fun regenerate() {
        viewModelScope.launch {
            _actionRejected.value = !sessionManager.regenerate(sessionId)
        }
    }

    companion object {
        const val ARG_SESSION_ID = "sessionId"

        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
