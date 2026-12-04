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

private const val ROLE_USER = "user"
