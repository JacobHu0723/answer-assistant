package com.jacob.answerassistant.ui.launch

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jacob.answerassistant.R
import com.jacob.answerassistant.di.IoDispatcher
import com.jacob.answerassistant.image.AlbumImageDecoder
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.PromptBuilder
import com.jacob.answerassistant.session.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the launch screen should do when the user taps an album error's action. */
enum class AlbumImportAction { Repick, RetrySubmit, OpenSettings }

/** Inline album-import failures; each carries the executable action the launch screen offers. */
enum class AlbumImportError(
    @StringRes val messageRes: Int,
    @StringRes val actionLabelRes: Int,
    val action: AlbumImportAction,
) {
    Decode(R.string.album_error_decode, R.string.album_action_repick, AlbumImportAction.Repick),
    TooLarge(R.string.album_error_oom, R.string.album_action_repick, AlbumImportAction.Repick),
    MissingConfig(
        R.string.album_error_config,
        R.string.album_action_open_settings,
        AlbumImportAction.OpenSettings,
    ),
    SubmitFailed(R.string.album_error_submit, R.string.launch_retry, AlbumImportAction.RetrySubmit),
}

/**
 * Album import (R59–R62): picking an image decodes it once on [ioDispatcher], hands it to
 * [SessionManager] as an `album` capture, and publishes the created session id for the screen
 * to navigate to. Nothing is created when decoding fails; a missing API key surfaces inline
 * instead of navigating. Imports are single-flight so a double pick can never start two streams.
 */
@HiltViewModel
class AlbumImportViewModel @Inject constructor(
    private val sessionManager: SessionManager,
    private val decoder: AlbumImageDecoder,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    /** The inline error's kind, or null when there is none. */
    private val _error = MutableStateFlow<AlbumImportError?>(null)
    val error: StateFlow<AlbumImportError?> = _error.asStateFlow()

    /** Session id once an import created its session; the screen navigates and acknowledges. */
    private val _createdSessionId = MutableStateFlow<String?>(null)
    val createdSessionId: StateFlow<String?> = _createdSessionId.asStateFlow()

    private var lastPickedUri: Uri? = null

    /** Clears the previous error before the user starts a new import or leaves for settings. */
    fun clearError() {
        _error.value = null
    }

    /**
     * A single image was picked: decode it and start answering right away. Ignored while an
     * import is already in flight, so a duplicate pick can never start a second stream.
     */
    fun onImagePicked(uri: Uri) {
        if (_isImporting.value) return
        lastPickedUri = uri
        submit(SOURCE_ALBUM) { decodeOrReportError(uri) }
    }

    fun onPhotoTaken(bitmap: Bitmap) {
        if (_isImporting.value) return
        lastPickedUri = null
        submit(PromptBuilder.CAMERA_SOURCE) { bitmap }
    }

    private fun submit(source: String, load: suspend () -> Bitmap?) {
        _error.value = null
        _isImporting.value = true

        viewModelScope.launch {
            try {
                val bitmap = load() ?: return@launch
                sessionManager.startCapture(bitmap, source)
                when (val outcome = awaitSession()) {
                    is Outcome.Created -> _createdSessionId.value = outcome.sessionId
                    Outcome.Configuration -> _error.value = AlbumImportError.MissingConfig
                    Outcome.Failed, null -> _error.value = AlbumImportError.SubmitFailed
                }
            } finally {
                _isImporting.value = false
            }
        }
    }

    /** Retries submitting the last picked image after a transient submit failure. */
    fun retry() {
        if (_error.value != AlbumImportError.SubmitFailed) return
        lastPickedUri?.let(::onImagePicked)
    }

    /** Called by the screen once it navigated to [createdSessionId]. */
    fun onSessionNavigationHandled() {
        _createdSessionId.value = null
    }

    /** Decodes [uri], mapping every failure to an inline error and returning null after one. */
    private suspend fun decodeOrReportError(uri: Uri): Bitmap? {
        val bitmap = try {
            withContext(ioDispatcher) { decoder.decode(uri) }
        } catch (outOfMemory: OutOfMemoryError) {
            _error.value = AlbumImportError.TooLarge
            return null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (bitmap == null) _error.value = AlbumImportError.Decode
        return bitmap
    }

    /**
     * Waits for the manager to publish a session id or a terminal error. Returns null on timeout,
     * so an import can never hang `isImporting` forever.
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

        /** Session creation saves the image first; allow for a slow device before giving up. */
        const val SUBMIT_TIMEOUT_MS = 15_000L
    }
}
