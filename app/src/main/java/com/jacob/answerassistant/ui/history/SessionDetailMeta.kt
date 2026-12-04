package com.jacob.answerassistant.ui.history

import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.db.MessageEntity
import java.time.Instant
import java.time.ZoneId

/**
 * Display name for the detail page's model chip: the provider that ships the model, or the
 * model id itself for a custom endpoint (the prototype's `.model-chip`).
 */
fun detailModelLabel(modelId: String): String {
    if (modelId.isBlank()) return ""
    val preset = ProviderPresets.all.firstOrNull { it.model == modelId }
    return preset?.name ?: modelId
}

/** 「N 轮对话」: one turn is one user question; the synthetic capture question is not a turn. */
fun detailTurnCount(messages: List<MessageEntity>): Int =
    detailVisibleMessages(messages).count { it.role == ROLE_USER }

/**
 * The rows the detail page lays out. The capture flow seeds every session with a synthetic
 * 「请解答截图中的题目」 question; the screenshot card stands in for it, so repeating it as a
 * user bubble would be noise. Album imports never carry that text.
 */
fun detailVisibleMessages(messages: List<MessageEntity>): List<MessageEntity> =
    messages.filterNot { it.role == ROLE_USER && it.content == SYNTHETIC_QUESTION }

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
