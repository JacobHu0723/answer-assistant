package com.jacob.answerassistant.designsystem.component

/** Header state of the folded thinking area. */
enum class ThinkingTitle { THINKING, STILL_THINKING, DONE }

/** Title plus optional elapsed time and character count shown by [ThinkingCard]. */
data class ThinkingHeader(
    val title: ThinkingTitle,
    val elapsedSeconds: Int?,
    val charCount: Int,
)

/** Thinking longer than this switches the header to 「仍在思考」 (Spec §10.3). */
internal const val STILL_THINKING_AFTER_SECONDS = 8

internal fun thinkingHeader(
    streaming: Boolean,
    elapsedSeconds: Int,
    reasoning: String,
): ThinkingHeader {
    val charCount = reasoning.count { !it.isWhitespace() }
    return if (streaming) {
        ThinkingHeader(
            title = if (elapsedSeconds > STILL_THINKING_AFTER_SECONDS) {
                ThinkingTitle.STILL_THINKING
            } else {
                ThinkingTitle.THINKING
            },
            elapsedSeconds = elapsedSeconds,
            charCount = charCount,
        )
    } else {
        ThinkingHeader(ThinkingTitle.DONE, elapsedSeconds = null, charCount = charCount)
    }
}
