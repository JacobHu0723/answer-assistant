package com.jacob.answerassistant.render

/**
 * Returns the text appended since [previous], or null when [next] is not a strict append.
 * Streaming grows the same document; new sessions, regenerations and history navigation
 * replace it and must go through `setDocument` instead.
 */
internal fun markdownAppendDelta(previous: String, next: String): String? =
    if (next.length > previous.length && next.startsWith(previous)) {
        next.substring(previous.length)
    } else {
        null
    }
