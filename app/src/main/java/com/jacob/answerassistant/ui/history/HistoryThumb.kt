package com.jacob.answerassistant.ui.history

import com.jacob.answerassistant.data.db.SessionEntity

/** Saved record count and screenshot bytes, used by the clear-history confirmation. */
data class HistoryUsage(val sessionCount: Int, val bytes: Long)

/**
 * The math glyph drawn on a history thumbnail, ported from the prototype's sample cards
 * (x², ∫, △, ∑, f(x)). The prototype picks the glyph to match the question, so this maps the
 * question's own notation to a glyph and falls back to x² for anything else.
 */
fun historyThumbGlyph(session: SessionEntity): String {
    val title = session.title
    return when {
        title.contains("∫") || title.contains("积分") -> "∫"
        title.contains("∑") || title.contains("级数") || title.contains("求和") -> "∑"
        title.contains("△") || title.contains("∠") || title.contains("三角形") -> "△"
        title.contains("f(x)") || title.contains("函数") -> "f(x)"
        else -> "x²"
    }
}

/**
 * Index of the thumbnail gradient for [session], stable across recompositions and process
 * restarts: the prototype cycles its three gradients (t1/t2/t3) across the list.
 */
fun historyThumbGradientIndex(session: SessionEntity): Int {
    val hash = session.id.hashCode()
    return ((hash % THUMB_GRADIENT_COUNT) + THUMB_GRADIENT_COUNT) % THUMB_GRADIENT_COUNT
}

/** Number of thumbnail gradients defined by the theme (`--thumb1..3`). */
const val THUMB_GRADIENT_COUNT = 3
