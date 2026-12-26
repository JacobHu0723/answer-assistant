package com.jacob.answerassistant.ai

import java.io.IOException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Streaming client for providers that implement the OpenAI chat-completions API.
 *
 * Provider-specific fields are gated by [ProviderConfig] capabilities:
 * - `image_url.detail` only when [ProviderConfig.supportsDetailParam];
 * - `thinking` disabled only when quick mode allows it, otherwise enabled for
 *   reasoning-capable providers that cannot disable it;
 * - `reasoning_effort` only when [ProviderConfig.defaultReasoningEffort] is set.
 */
class OpenAiCompatibleClient(
    private val httpClient: OkHttpClient,
) : AiClient {

    override fun stream(
        config: ProviderConfig,
        apiKey: String,
        messages: List<ChatMessage>,
        quickMode: Boolean,
    ): Flow<ChatStreamEvent> = flow {
        val request = try {
            buildRequest(config, apiKey, messages, quickMode)
        } catch (e: IllegalArgumentException) {
            emit(ChatStreamEvent.Failure(AiErrorKind.UNKNOWN, e.message ?: "Invalid request"))
            return@flow
        }

        val call = httpClient.newCall(request)
        coroutineScope {
            // The read below blocks and cannot observe coroutine cancellation, so a
            // watcher closes the call; that unblocks the socket read promptly.
            // UNDISPATCHED installs the try/finally before the blocking read starts, so
            // cancellation can never arrive before the watcher is listening.
            val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }

            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        emit(
                            ChatStreamEvent.Failure(
                                kind = mapHttpStatus(response.code),
                                message = "HTTP ${response.code}",
                            ),
                        )
                        return@use
                    }

                    val body = response.body
                    if (body == null) {
                        emit(ChatStreamEvent.Failure(AiErrorKind.SERVER, "模型未返回数据，请重试"))
                        return@use
                    }

                    val sseParser = SseParser()
                    val chunkParser = ChatChunkParser()
                    val source = body.source()
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        for (event in sseParser.feed(line)) {
                            val events = when (event) {
                                SseEvent.Done -> listOf(ChatStreamEvent.Done)
                                is SseEvent.Data -> chunkParser.parseEvents(event.json)
                            }
                            for (parsed in events) {
                                emit(parsed)
                                if (parsed == ChatStreamEvent.Done || parsed is ChatStreamEvent.Failure) return@use
                            }
                        }
                    }
                    emit(ChatStreamEvent.Failure(AiErrorKind.NETWORK, "回答中途断开，请重试"))
                }
            } catch (e: IOException) {
                // A cancelled flow closes the call, which surfaces as IOException; do
                // not report that as a failure.
                if (currentCoroutineContext().isActive) {
                    emit(ChatStreamEvent.Failure(AiErrorKind.NETWORK, e.message ?: "Network error"))
                }
            } finally {
                watcher.cancel()
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun buildRequest(
        config: ProviderConfig,
        apiKey: String,
        messages: List<ChatMessage>,
        quickMode: Boolean,
    ): Request {
        val payload = buildJsonObject {
            put("model", config.model)
            putJsonArray("messages") {
                messages.forEach { add(it.toJson(config)) }
            }
            put("stream", true)
            put("max_tokens", MAX_TOKENS)
            put("temperature", TEMPERATURE)
            put("top_p", TOP_P)

            thinkingType(config, quickMode)?.let { type ->
                putJsonObject("thinking") { put("type", type) }
            }
            reasoningEffort(config, quickMode)?.let { put("reasoning_effort", it) }
        }

        val url = config.baseUrl.trimEnd('/') + CHAT_COMPLETIONS_PATH
        return Request.Builder()
            .url(url)
            .header("Accept", "text/event-stream")
            .header("Authorization", "Bearer $apiKey")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
    }

    private fun ChatMessage.toJson(config: ProviderConfig): JsonObject = buildJsonObject {
        put("role", role)
        val image = imageBase64
        if (image == null) {
            put("content", content)
        } else {
            putJsonArray("content") {
                add(
                    buildJsonObject {
                        put("type", "text")
                        put("text", content)
                    },
                )
                add(
                    buildJsonObject {
                        put("type", "image_url")
                        putJsonObject("image_url") {
                            put("url", "$IMAGE_DATA_PREFIX$image")
                            if (config.supportsDetailParam) {
                                put("detail", "high")
                            }
                        }
                    },
                )
            }
        }
    }

    private fun thinkingType(config: ProviderConfig, quickMode: Boolean): String? = when {
        quickMode && config.thinkingCanDisable -> "disabled"
        !config.thinkingCanDisable && config.defaultReasoningEffort != null -> "enabled"
        else -> null
    }

    private fun reasoningEffort(config: ProviderConfig, quickMode: Boolean): String? =
        config.defaultReasoningEffort?.let { if (quickMode) QUICK_REASONING_EFFORT else it }

    private fun mapHttpStatus(code: Int): AiErrorKind = when {
        code == 401 || code == 403 -> AiErrorKind.AUTH
        code == 429 -> AiErrorKind.RATE_LIMIT
        code in 500..599 -> AiErrorKind.SERVER
        else -> AiErrorKind.UNKNOWN
    }

    private companion object {
        const val CHAT_COMPLETIONS_PATH = "/chat/completions"
        const val MAX_TOKENS = 32_768
        const val TEMPERATURE = 1.0
        const val TOP_P = 0.95
        const val QUICK_REASONING_EFFORT = "low"
        const val IMAGE_DATA_PREFIX = "data:image/jpeg;base64,"
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
