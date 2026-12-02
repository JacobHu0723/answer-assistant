package com.jacob.answerassistant.ui.history

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.db.SessionEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test

/** Date grouping for the history list (spec §12.1). */
class HistoryDateGroupingTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")
    private val today = LocalDate.of(2026, 12, 2)
    private val now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun empty_input_has_no_groups() {
        assertThat(groupSessionsByDate(emptyList(), now, zone, TODAY, YESTERDAY)).isEmpty()
    }

    @Test
    fun today_sessions_use_the_today_label() {
        val groups = groupSessionsByDate(
            listOf(session("s1", today)),
            now,
            zone,
            TODAY,
            YESTERDAY,
        )

        assertThat(groups.map { it.label }).containsExactly(TODAY)
        assertThat(groups.single().sessions.map { it.id }).containsExactly("s1")
    }

    @Test
    fun yesterday_sessions_use_the_yesterday_label() {
        val groups = groupSessionsByDate(
            listOf(session("s1", today.minusDays(1))),
            now,
            zone,
            TODAY,
            YESTERDAY,
        )

        assertThat(groups.map { it.label }).containsExactly(YESTERDAY)
    }

    @Test
    fun older_sessions_in_the_same_year_use_month_and_day() {
        val groups = groupSessionsByDate(
            listOf(session("s1", today.minusDays(2))),
            now,
            zone,
            TODAY,
            YESTERDAY,
        )

        assertThat(groups.map { it.label }).containsExactly("11月30日")
    }

    @Test
    fun sessions_from_a_previous_year_include_the_year() {
        val groups = groupSessionsByDate(
            listOf(session("s1", LocalDate.of(2025, 3, 8))),
            now,
            zone,
            TODAY,
            YESTERDAY,
        )

        assertThat(groups.map { it.label }).containsExactly("2025年3月8日")
    }

    @Test
    fun groups_keep_newest_first_order_and_incoming_order_inside_a_group() {
        val groups = groupSessionsByDate(
            listOf(
                session("s3", today),
                session("s2", today),
                session("s1", today.minusDays(1)),
                session("s0", LocalDate.of(2025, 12, 31)),
            ),
            now,
            zone,
            TODAY,
            YESTERDAY,
        )

        assertThat(groups.map { it.label })
            .containsExactly(TODAY, YESTERDAY, "2025年12月31日").inOrder()
        assertThat(groups.first().sessions.map { it.id }).containsExactly("s3", "s2").inOrder()
    }

    @Test
    fun a_search_filtered_list_is_grouped_the_same_way() {
        // Search returns a subset, often spanning several days; every surviving session keeps
        // its group and the groups stay newest first.
        val filtered = listOf(
            session("s2", today),
            session("s1", today.minusDays(1)),
        )

        val groups = groupSessionsByDate(filtered, now, zone, TODAY, YESTERDAY)

        assertThat(groups.map { it.label }).containsExactly(TODAY, YESTERDAY).inOrder()
        assertThat(groups.flatMap { group -> group.sessions.map { it.id } })
            .containsExactly("s2", "s1").inOrder()
    }

    private fun session(id: String, date: LocalDate) = SessionEntity(
        id = id,
        createdAt = date.atStartOfDay(zone).toInstant().toEpochMilli(),
        updatedAt = date.atStartOfDay(zone).toInstant().toEpochMilli(),
        source = "screen",
        imagePath = "history/$id.webp",
        title = "答案首行",
        modelId = "model",
    )

    private companion object {
        const val TODAY = "今天"
        const val YESTERDAY = "昨天"
    }
}
