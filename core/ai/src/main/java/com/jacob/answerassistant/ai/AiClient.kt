package com.jacob.answerassistant.ai

import kotlinx.coroutines.flow.Flow

/** Streams a chat completion. The flow ends with [ChatStreamEvent.Done] or [ChatStreamEvent.Failure]. */
interface AiClient {
    fun stream(
        config: ProviderConfig,
        apiKey: String,
        messages: List<ChatMessage>,
        quickMode: Boolean,
    ): Flow<ChatStreamEvent>
}
