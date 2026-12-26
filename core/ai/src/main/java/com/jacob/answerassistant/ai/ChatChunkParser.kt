package com.jacob.answerassistant.ai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Parses one OpenAI-compatible streaming chunk into a [ChatStreamEvent].
 *
 * Returns null when the chunk carries no text (role-only deltas, keep-alives,
 * malformed JSON) so the client can silently skip it.
 */
class ChatChunkParser {

    fun parse(dataJson: String): ChatStreamEvent? = parseEvents(dataJson).firstOrNull()

    /** A final chunk may contain both output and its finish reason. */
    fun parseEvents(dataJson: String): List<ChatStreamEvent> {
        val trimmed = dataJson.trim()
        if (trimmed == DONE_MARKER) return listOf(ChatStreamEvent.Done)

        val envelope = try {
            json.decodeFromString<ChunkEnvelope>(trimmed)
        } catch (e: IllegalArgumentException) {
            return emptyList()
        }

        if (envelope.error != null) {
            return listOf(ChatStreamEvent.Failure(AiErrorKind.SERVER, "模型服务返回错误，请重试"))
        }
        val choice = envelope.choices?.firstOrNull() ?: return emptyList()
        val delta = choice.delta
        val reasoning = delta?.reasoningContent ?: delta?.reasoning
        val content = delta?.content
        return buildList {
            if (!reasoning.isNullOrEmpty()) add(ChatStreamEvent.Reasoning(reasoning))
            if (!content.isNullOrEmpty()) add(ChatStreamEvent.Content(content))
            when (choice.finishReason) {
                null, "" -> Unit
                "stop" -> add(ChatStreamEvent.Done)
                "length" -> add(ChatStreamEvent.Failure(AiErrorKind.UNKNOWN, "已达到输出上限，回答不完整，请追问或切换模型"))
                else -> add(ChatStreamEvent.Failure(AiErrorKind.UNKNOWN, "模型未正常完成回答，请重试或切换模型"))
            }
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
        val error: JsonElement? = null,
    )

    @Serializable
    private data class ChunkChoice(
        val delta: ChunkDelta? = null,
        @SerialName("finish_reason") val finishReason: String? = null,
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
