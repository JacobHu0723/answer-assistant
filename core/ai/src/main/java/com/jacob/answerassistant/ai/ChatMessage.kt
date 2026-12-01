package com.jacob.answerassistant.ai

/**
 * One chat message.
 *
 * [imageBase64] is raw Base64 without a data-URL prefix; when present, the message
 * content is sent as a text + image array instead of a plain string.
 */
data class ChatMessage(
    val role: String,
    val content: String,
    val imageBase64: String? = null,
)
