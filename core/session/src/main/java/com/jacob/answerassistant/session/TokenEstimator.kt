package com.jacob.answerassistant.session

import com.jacob.answerassistant.ai.ChatMessage
import kotlin.math.ceil

/**
 * Conservative prompt size estimate: one token per [CHARS_PER_TOKEN] characters,
 * plus a flat [IMAGE_TOKENS] for every message that carries an image.
 *
 * The estimate deliberately ignores tokenizer details; it only has to be stable
 * enough to keep a request under the provider's context window.
 */
class TokenEstimator {

    fun estimate(message: ChatMessage): Int {
        val textTokens = ceil(message.content.length / CHARS_PER_TOKEN).toInt()
        val imageTokens = if (message.imageBase64.isNullOrEmpty()) 0 else IMAGE_TOKENS
        return textTokens + imageTokens
    }

    fun estimate(messages: List<ChatMessage>): Int = messages.sumOf { estimate(it) }

    companion object {
        const val CHARS_PER_TOKEN = 1.5
        const val IMAGE_TOKENS = 4_000
    }
}
