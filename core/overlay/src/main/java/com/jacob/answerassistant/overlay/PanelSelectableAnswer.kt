package com.jacob.answerassistant.overlay

import com.jacob.answerassistant.session.SessionState

/**
 * True when the panel body currently renders the answer WebView, i.e. there is text the user
 * can select. Mirrors the content's `when`: a capture error and a configuration error replace
 * the answer; a session error keeps it only when the answer survives.
 */
internal fun panelHasSelectableAnswer(
    state: SessionState,
    lastAnswer: String?,
    localError: String?,
): Boolean {
    val streaming = state is SessionState.Streaming
    val streamingAnswer = (state as? SessionState.Streaming)?.answer
    val answer = when {
        !streamingAnswer.isNullOrEmpty() -> streamingAnswer
        !lastAnswer.isNullOrEmpty() -> lastAnswer
        else -> ""
    }
    if (answer.isEmpty()) return false
    if (localError != null && !streaming) return false
    val stateError = state as? SessionState.Error
    return stateError == null || stateError.sessionId.isNotEmpty()
}
