package com.jacob.answerassistant.ai

/**
 * Describes an OpenAI-compatible provider.
 *
 * The capability flags decide which provider-specific request fields may be sent:
 * [supportsDetailParam] enables `image_url.detail`, [thinkingCanDisable] allows the
 * `thinking` switch to be turned off in quick mode, and [defaultReasoningEffort]
 * (when non-null) marks a reasoning-capable model that accepts `reasoning_effort`.
 */
data class ProviderConfig(
    val id: String,
    val name: String,
    val baseUrl: String,
    val model: String,
    val supportsDetailParam: Boolean = false,
    val thinkingCanDisable: Boolean = false,
    val defaultReasoningEffort: String? = null,
)
