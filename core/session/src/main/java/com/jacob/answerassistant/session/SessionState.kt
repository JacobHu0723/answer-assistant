package com.jacob.answerassistant.session

import com.jacob.answerassistant.ai.AiErrorKind

/** The visible state of the single active answer stream. */
sealed interface SessionState {

    /** Nothing is streaming; any previous answer is only available from the store. */
    data object Idle : SessionState

    /**
     * A stream is running for [sessionId]; [answer] and [reasoning] are the partial texts.
     * [contextCompressed] is true when this request's history was truncated (Spec §10.6); it
     * survives every update of the same stream.
     */
    data class Streaming(
        val sessionId: String,
        val answer: String,
        val reasoning: String,
        val contextCompressed: Boolean = false,
    ) : SessionState

    /**
     * The last request failed. [sessionId] is empty when the request could not even
     * create a session (for example, no API key is configured). [actions] are the
     * recovery controls the UI must offer for this failure.
     */
    data class Error(
        val sessionId: String,
        val message: String,
        val kind: AiErrorKind,
        val actions: Set<RecoveryAction> = kind.defaultRecoveryActions(),
    ) : SessionState
}
