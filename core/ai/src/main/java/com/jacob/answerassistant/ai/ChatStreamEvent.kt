package com.jacob.answerassistant.ai

/** Events emitted while streaming a chat completion. */
sealed interface ChatStreamEvent {

    data class Content(val text: String) : ChatStreamEvent

    data class Reasoning(val text: String) : ChatStreamEvent

    data object Done : ChatStreamEvent

    data class Failure(val kind: AiErrorKind, val message: String) : ChatStreamEvent
}

enum class AiErrorKind {
    AUTH,
    RATE_LIMIT,
    NETWORK,
    SERVER,
    CANCELLED,
    UNKNOWN,
}
