package com.jacob.answerassistant.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.data.image.ImageStore
import com.jacob.answerassistant.data.repository.SessionStore
import com.jacob.answerassistant.di.IoDispatcher
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Backs the history tab (R46): the newest-first session list, debounced search over titles
 * and answer text, single-session deletion, and the clear-all confirmation's usage figure.
 */
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val sessionStore: SessionStore,
    private val sessionManager: SessionManager,
    private val overlayController: OverlayController,
    private val imageStore: ImageStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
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

    /** Bumped after a successful clear so the usage re-measures even when the rows were gone. */
    private val usageRefresh = MutableStateFlow(0L)

    private val _isClearing = MutableStateFlow(false)

    /** True while [clearAll] runs, so the dialog cannot start a second clear. */
    val isClearing: StateFlow<Boolean> = _isClearing.asStateFlow()

    private val _clearFailed = MutableStateFlow(false)

    /** True when the last clear attempt failed; reset by the next attempt. */
    val clearFailed: StateFlow<Boolean> = _clearFailed.asStateFlow()

    /**
     * Saved record count and screenshot bytes for the clear-all dialog. A failed screenshot
     * measurement degrades to 0 bytes instead of ending the flow and freezing the count.
     */
    val usage: StateFlow<HistoryUsage> = combine(
        sessionStore.observeSessions().catch { failure ->
            if (failure is CancellationException) throw failure
            emit(emptyList())
        },
        usageRefresh,
    ) { sessions, _ ->
        val bytes = try {
            imageStore.totalBytes()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            0L
        }
        HistoryUsage(sessions.size, bytes)
    }
        .flowOn(ioDispatcher)
        .stateIn(viewModelScope, SharingStarted.Eagerly, HistoryUsage(0, 0))

    /** Updates the search text; the list follows after [SEARCH_DEBOUNCE_MS]. */
    fun search(q: String) {
        _query.value = q
    }

    /** Re-measures the screenshot bytes after the screen resumes; sizes change off screen. */
    fun refreshUsage() {
        usageRefresh.update { it + 1 }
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

    /**
     * Deletes every history row and screenshot (including orphaned screenshots). Single-flight;
     * a failure is reported through [clearFailed], never thrown.
     */
    fun clearAll() {
        if (_isClearing.value) return
        _isClearing.value = true
        _clearFailed.value = false
        viewModelScope.launch {
            try {
                // Never clear underneath a live stream: it would keep billing and publish an
                // answer for a session that no longer exists (I8). The manager flag, not the
                // published state, covers the window between launch and the first Streaming
                // emission (T18 review F8).
                if (sessionManager.isStreaming) {
                    sessionManager.exitAll()
                    overlayController.dismissPanel()
                }
                withContext(ioDispatcher) { sessionStore.clearAll() }
                // A retry after a partial clear has no rows left to delete, so the sessions flow
                // does not emit; re-measure explicitly so the dialog leaves the orphan state.
                usageRefresh.update { it + 1 }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _clearFailed.value = true
            } finally {
                _isClearing.value = false
            }
        }
    }

    companion object {
        /** Debounce applied to a non-empty search query. */
        const val SEARCH_DEBOUNCE_MS = 250L

        private const val STOP_TIMEOUT_MS = 5_000L
    }
}
