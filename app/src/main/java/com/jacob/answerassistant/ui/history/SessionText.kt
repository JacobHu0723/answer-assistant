package com.jacob.answerassistant.ui.history

import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity

/**
 * The text a history card and the detail page headline: the question the model recognized in the
 * screenshot, never the answer. Sessions saved before the `question` column existed (and album
 * imports that carry no header) fall back to the stored title, which is all they have.
 */
fun sessionHeadline(question: String, title: String): String =
    question.ifBlank { title }.trim()

/** [sessionHeadline] for a saved session. */
fun sessionHeadline(session: SessionEntity): String =
    sessionHeadline(question = session.question, title = session.title)

/**
 * The text shown in the detail page's image card: the recognized question, standing in for the
 * screenshot the prototype displays there. A row saved before the `question` column existed only
 * has an answer-derived title, so its first real question is preferred over that title; the title
 * is the last resort.
 */
fun detailQuestionText(session: SessionEntity, messages: List<MessageEntity>): String {
    session.question.trim().takeIf { it.isNotEmpty() }?.let { return it }
    detailVisibleMessages(messages).firstOrNull { it.role == ROLE_USER }?.content?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { return it }
    return session.title.trim()
}

/**
 * True when the recognized question carries inline or display math. The question card renders
 * those through the KaTeX page; a plain sentence stays a Compose [androidx.compose.material3.Text]
 * so it keeps its ellipsis and costs no WebView.
 */
fun questionHasMath(question: String): Boolean = question.contains('$')

/** The screenshot stand-in's height; a short question never shrinks the card below it. */
const val QUESTION_CARD_MIN_HEIGHT_DP = 156

/**
 * Card height for a math question: the rendered content plus the card's vertical padding (14dp
 * top and [bottomPaddingDp], which leaves room for the missing-screenshot note). The WebView maps
 * CSS px to dp on this page, so the reported height is already dp. No upper cap: the stored
 * question is bounded (see MAX_QUESTION_LENGTH) and the detail page scrolls, so cutting it off
 * is never necessary.
 */
fun questionCardHeightDp(contentHeightPx: Int, bottomPaddingDp: Int): Int =
    (contentHeightPx + 14 + bottomPaddingDp).coerceAtLeast(QUESTION_CARD_MIN_HEIGHT_DP)

private const val ROLE_USER = "user"
