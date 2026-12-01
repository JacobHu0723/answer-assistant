package com.jacob.answerassistant.ui.launch

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jacob.answerassistant.R
import com.jacob.answerassistant.di.IoDispatcher
import com.jacob.answerassistant.image.AlbumImageDecoder
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** One-shot requests the album screen needs the Activity to perform. */
sealed interface AlbumEvent {

    /** Navigate to the session detail screen of a freshly started album session. */
    data class NavigateToSession(val sessionId: String) : AlbumEvent

    /** Ask the Activity to launch the system photo picker. */
    data object OpenPicker : AlbumEvent
}

/**
 * Album import (R59–R62): preview a picked image, decode it once on [ioDispatcher], hand it to
 * [SessionManager] as an `album` capture, and follow the manager until it publishes the session
 * id. Nothing is created when decoding fails; a missing API key surfaces inline instead of
 * navigating. Submits are single-flight so a double tap can never start two streams.
 */
@HiltViewModel
class AlbumImportViewModel @Inject constructor(
    private val sessionManager: SessionManager,
    private val decoder: AlbumImageDecoder,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _previewUri = MutableStateFlow<Uri?>(null)
    val previewUri: StateFlow<Uri?> = _previewUri.asStateFlow()

    private val _isSubmitting = MutableStateFlow(false)
    val isSubmitting: StateFlow<Boolean> = _isSubmitting.asStateFlow()

    /** The inline error's string resource, or null when there is none. */
    private val _error = MutableStateFlow<Int?>(null)
    val error: StateFlow<Int?> = _error.asStateFlow()

    private val _events = MutableSharedFlow<AlbumEvent>(extraBufferCapacity = EVENTS_BUFFER)
    val events: SharedFlow<AlbumEvent> = _events.asSharedFlow()

    /** Picker button: ask the Activity to open the photo picker; ignored while submitting. */
    fun onPickPressed() {
        if (_isSubmitting.value) return
        _events.tryEmit(AlbumEvent.OpenPicker)
    }

    /** A single image was picked; show it as the preview and clear any previous error. */
    fun onImagePicked(uri: Uri) {
        _previewUri.value = uri
        _error.value = null
    }

    /** Decodes the preview and starts an album capture; success navigates, failures stay inline. */
    fun submit() {
        if (_isSubmitting.value) return
        val uri = _previewUri.value ?: return
        _isSubmitting.value = true
        _error.value = null

        viewModelScope.launch {
            try {
                val bitmap = decodeOrReportError(uri) ?: return@launch
                sessionManager.startCapture(bitmap, SOURCE_ALBUM)
                when (val outcome = awaitSession()) {
                    is Outcome.Created ->
                        _events.emit(AlbumEvent.NavigateToSession(outcome.sessionId))
                    Outcome.Configuration ->
                        _error.value = R.string.album_error_config
                    Outcome.Failed, null ->
                        _error.value = R.string.album_error_submit
                }
            } finally {
                _isSubmitting.value = false
            }
        }
    }

    /** Decodes [uri], mapping every failure to an inline error and returning null after one. */
    private suspend fun decodeOrReportError(uri: Uri): Bitmap? {
        val bitmap = try {
            withContext(ioDispatcher) { decoder.decode(uri) }
        } catch (outOfMemory: OutOfMemoryError) {
            _error.value = R.string.album_error_oom
            return null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (bitmap == null) _error.value = R.string.album_error_decode
        return bitmap
    }

    /**
     * Waits for the manager to publish a session id or a terminal error. Returns null on timeout,
     * so a submit can never hang `isSubmitting` forever.
     */
    private suspend fun awaitSession(): Outcome? = withTimeoutOrNull(SUBMIT_TIMEOUT_MS) {
        combine(sessionManager.currentSessionId, sessionManager.state) { sessionId, sessionState ->
            when {
                sessionId != null -> Outcome.Created(sessionId)
                sessionState is SessionState.Error && sessionState.sessionId.isEmpty() ->
                    Outcome.Configuration
                sessionState is SessionState.Error -> Outcome.Failed
                else -> null
            }
        }.first { it != null }
    }

    private sealed interface Outcome {
        data class Created(val sessionId: String) : Outcome
        data object Configuration : Outcome
        data object Failed : Outcome
    }

    private companion object {
        const val SOURCE_ALBUM = "album"
        const val EVENTS_BUFFER = 4

        /** Session creation saves the image first; allow for a slow device before giving up. */
        const val SUBMIT_TIMEOUT_MS = 15_000L
    }
}
