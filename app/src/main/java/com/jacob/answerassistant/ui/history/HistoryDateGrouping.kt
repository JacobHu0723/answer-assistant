package com.jacob.answerassistant.ui.history

import com.jacob.answerassistant.data.db.SessionEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One date section of the history list. */
data class HistoryGroup(
    val label: String,
    val sessions: List<SessionEntity>,
)

/**
 * Groups the newest-first [sessions] into date sections (spec §12.1): today, yesterday, an older
 * day in the current year, or a day in another year. The incoming order is kept inside a group
 * and across groups, so the first session of a day defines where that day appears.
 *
 * The today/yesterday labels come from the caller so the screen can resolve string resources
 * while this stays a pure JVM-testable function. `now` and `zone` are injected for the same
 * reason.
 */
fun groupSessionsByDate(
    sessions: List<SessionEntity>,
    now: Long,
    zone: ZoneId,
    todayLabel: String,
    yesterdayLabel: String,
): List<HistoryGroup> {
    if (sessions.isEmpty()) return emptyList()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val yesterday = today.minusDays(1)
    val byDate = LinkedHashMap<LocalDate, MutableList<SessionEntity>>()
    sessions.forEach { session ->
        val date = Instant.ofEpochMilli(session.updatedAt).atZone(zone).toLocalDate()
        byDate.getOrPut(date) { mutableListOf() }.add(session)
    }
    return byDate.map { (date, daySessions) ->
        HistoryGroup(
            label = dateLabel(date, today, yesterday, todayLabel, yesterdayLabel),
            sessions = daySessions,
        )
    }
}

private fun dateLabel(
    date: LocalDate,
    today: LocalDate,
    yesterday: LocalDate,
    todayLabel: String,
    yesterdayLabel: String,
): String = when {
    date == today -> todayLabel
    date == yesterday -> yesterdayLabel
    date.year == today.year -> "${date.monthValue}月${date.dayOfMonth}日"
    else -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日"
}
