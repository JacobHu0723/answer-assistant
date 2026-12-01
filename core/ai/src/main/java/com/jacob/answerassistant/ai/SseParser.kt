package com.jacob.answerassistant.ai

/** A single server-sent event that matters to the client. */
sealed interface SseEvent {

    /** A `data:` payload containing one JSON chunk. */
    data class Data(val json: String) : SseEvent

    /** The `data: [DONE]` terminal marker. */
    data object Done : SseEvent
}

/**
 * Line-oriented parser for the `text/event-stream` format.
 *
 * Blank lines, comments (`:` prefix) and every field except `data` are ignored.
 */
class SseParser {

    fun feed(line: String): List<SseEvent> {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(":")) return emptyList()
        if (!trimmed.startsWith(DATA_FIELD)) return emptyList()

        val payload = trimmed.removePrefix(DATA_FIELD).trim()
        return when {
            payload.isEmpty() -> emptyList()
            payload == DONE_MARKER -> listOf(SseEvent.Done)
            else -> listOf(SseEvent.Data(payload))
        }
    }

    private companion object {
        const val DATA_FIELD = "data:"
        const val DONE_MARKER = "[DONE]"
    }
}
