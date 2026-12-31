package com.jacob.answerassistant.ui.history

import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.session.PromptBuilder
import java.time.Instant
import java.time.ZoneId

/**
 * 「N 轮对话」: one turn is one user question. The synthetic capture question counts as the first
 * turn — the screenshot is a real question, the detail page only hides its bubble because the
 * card stands in for it.
 */
fun detailTurnCount(messages: List<MessageEntity>): Int =
    messages.count { it.role == ROLE_USER }

/**
 * The rows the detail page lays out. The capture flow seeds every session with a synthetic
 * question which is already represented by the image card.
 */
fun detailVisibleMessages(messages: List<MessageEntity>): List<MessageEntity> =
    messages.filterIndexed { index, message ->
        message.role != ROLE_USER || (message.content != SYNTHETIC_QUESTION &&
            !(index == 0 && message.content == PromptBuilder.CAMERA_QUESTION))
    }

/** Kept in sync with `SessionManager.INITIAL_USER_TEXT`. */
internal const val SYNTHETIC_QUESTION = "请解答截图中的题目"

/**
 * The detail meta row's timestamp: the prototype's 「今天 14:32」 form. Older days show the date
 * instead of 今天 / 昨天, matching the history list's grouping vocabulary.
 */
fun detailTimestamp(
    millis: Long,
    now: Long,
    zone: ZoneId,
    todayLabel: String,
    yesterdayLabel: String,
): String {
    if (millis <= 0L) return ""
    val date = Instant.ofEpochMilli(millis).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val label = when (date.toLocalDate()) {
        today -> todayLabel
        today.minusDays(1) -> yesterdayLabel
        else -> if (date.year == today.year) {
            "${date.monthValue}月${date.dayOfMonth}日"
        } else {
            "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
        }
    }
    val clock = "%02d:%02d".format(date.hour, date.minute)
    return "$label $clock"
}

private const val ROLE_USER = "user"
