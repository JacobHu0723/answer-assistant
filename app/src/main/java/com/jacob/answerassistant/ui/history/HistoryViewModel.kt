package com.jacob.answerassistant.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.data.repository.SessionStore
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Backs the history tab (R46): the newest-first session list, debounced search over titles
 * and answer text, and single-session deletion.
 */
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val sessionStore: SessionStore,
    private val sessionManager: SessionManager,
    private val overlayController: OverlayController,
) : ViewModel() {

    private val _query = MutableStateFlow("")

    /** The current search text, owned here so navigation keeps a single source of truth (R46). */
    val query: StateFlow<String> = _query.asStateFlow()

    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val sessions: StateFlow<List<SessionEntity>> = _query
        // An empty field restores the full list immediately; typing is debounced.
        .debounce { text -> if (text.isBlank()) 0L else SEARCH_DEBOUNCE_MS }
        .distinctUntilChanged()
        .flatMapLatest { text ->
            if (text.isBlank()) sessionStore.observeSessions() else sessionStore.search(text)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** Updates the search text; the list follows after [SEARCH_DEBOUNCE_MS]. */
    fun search(q: String) {
        _query.value = q
    }

    /** Deletes one session and its stored screenshot. */
    fun delete(id: String) {
        val streamingId = (sessionManager.state.value as? SessionState.Streaming)?.sessionId
        if (streamingId == id) {
            // Stop before deleting: the stream would otherwise keep writing to a deleted row.
            sessionManager.stop()
            overlayController.dismissPanel()
        }
        viewModelScope.launch { sessionStore.deleteSession(id) }
    }

    companion object {
        /** Debounce applied to a non-empty search query. */
        const val SEARCH_DEBOUNCE_MS = 250L

        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
