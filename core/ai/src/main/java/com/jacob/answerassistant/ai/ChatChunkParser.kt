package com.jacob.answerassistant.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Parses one OpenAI-compatible streaming chunk into a [ChatStreamEvent].
 *
 * Returns null when the chunk carries no text (role-only deltas, keep-alives,
 * malformed JSON) so the client can silently skip it.
 */
class ChatChunkParser {

    fun parse(dataJson: String): ChatStreamEvent? {
        val trimmed = dataJson.trim()
        if (trimmed == DONE_MARKER) return ChatStreamEvent.Done

        val envelope = try {
            json.decodeFromString<ChunkEnvelope>(trimmed)
        } catch (e: IllegalArgumentException) {
            return null
        }

        val delta = envelope.choices?.firstOrNull()?.delta ?: return null
        val reasoning = delta.reasoningContent ?: delta.reasoning
        val content = delta.content
        return when {
            !content.isNullOrEmpty() -> ChatStreamEvent.Content(content)
            !reasoning.isNullOrEmpty() -> ChatStreamEvent.Reasoning(reasoning)
            else -> null
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    @Serializable
    private data class ChunkEnvelope(
        val choices: List<ChunkChoice>? = null,
    )

    @Serializable
    private data class ChunkChoice(
        val delta: ChunkDelta? = null,
    )

    @Serializable
    private data class ChunkDelta(
        val content: String? = null,
        @SerialName("reasoning_content") val reasoningContent: String? = null,
        val reasoning: String? = null,
    )

    private companion object {
        const val DONE_MARKER = "[DONE]"
    }
}
