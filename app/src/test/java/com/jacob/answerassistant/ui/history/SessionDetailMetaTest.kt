package com.jacob.answerassistant.ui.history

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.db.MessageEntity
import java.time.Instant
import java.time.ZoneId
import org.junit.Test

/** Pure helpers behind the detail page's meta row (model chip, turn count, timestamp). */
class SessionDetailMetaTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-12-03T10:00:00Z").toEpochMilli()

    private fun message(id: String, role: String) = MessageEntity(
        id = id,
        sessionId = "s1",
        role = role,
        content = "",
        reasoning = null,
        modelId = null,
        status = "done",
        createdAt = 0L,
    )

    @Test
    fun a_built_in_model_shows_its_provider_name() {
        assertThat(detailModelLabel("deepseek-flash")).isEqualTo("DeepSeek")
        assertThat(detailModelLabel("glm-5.3-flash")).isEqualTo("智谱")
    }

    @Test
    fun an_unknown_model_keeps_its_id() {
        assertThat(detailModelLabel("gpt-4o-mini")).isEqualTo("gpt-4o-mini")
    }

    @Test
    fun a_blank_model_has_no_label() {
        assertThat(detailModelLabel("")).isEmpty()
    }

    @Test
    fun turns_count_the_user_questions() {
        val messages = listOf(
            message("m1", "user"),
            message("m2", "assistant"),
            message("m3", "user"),
        )

        assertThat(detailTurnCount(messages)).isEqualTo(2)
        assertThat(detailTurnCount(emptyList())).isEqualTo(0)
    }

    @Test
    fun today_uses_the_today_label_and_the_clock_time() {
        val updated = Instant.parse("2026-12-03T06:32:00Z").toEpochMilli()

        assertThat(detailTimestamp(updated, now, zone, "今天", "昨天")).isEqualTo("今天 14:32")
    }

    @Test
    fun yesterday_uses_the_yesterday_label() {
        val updated = Instant.parse("2026-12-02T01:05:00Z").toEpochMilli()

        assertThat(detailTimestamp(updated, now, zone, "今天", "昨天")).isEqualTo("昨天 09:05")
    }

    @Test
    fun an_older_day_in_the_same_year_shows_month_and_day() {
        val updated = Instant.parse("2026-11-01T01:05:00Z").toEpochMilli()

        assertThat(detailTimestamp(updated, now, zone, "今天", "昨天")).isEqualTo("11月1日 09:05")
    }

    @Test
    fun another_year_shows_the_full_date() {
        val updated = Instant.parse("2025-12-01T01:05:00Z").toEpochMilli()

        assertThat(detailTimestamp(updated, now, zone, "今天", "昨天"))
            .isEqualTo("2025年12月1日 09:05")
    }

    @Test
    fun a_missing_timestamp_is_blank() {
        assertThat(detailTimestamp(0L, now, zone, "今天", "昨天")).isEmpty()
    }

    @Test
    fun the_capture_placeholder_question_is_not_listed() {
        // The capture flow seeds every session with a synthetic question; the detail page shows
        // the screenshot card in its place, so the row must not repeat it as a user bubble.
        val messages = listOf(
            message("m1", "user").copy(content = "请解答截图中的题目"),
            message("m2", "assistant"),
            message("m3", "user").copy(content = "为什么是 5？"),
        )

        assertThat(detailVisibleMessages(messages).map { it.id }).containsExactly("m2", "m3")
    }

    @Test
    fun a_real_first_question_is_listed() {
        val messages = listOf(
            message("m1", "user").copy(content = "求斜边长度"),
            message("m2", "assistant"),
        )

        assertThat(detailVisibleMessages(messages).map { it.id }).containsExactly("m1", "m2")
    }

    @Test
    fun an_album_import_question_is_listed() {
        // Album imports carry the user's own words (or a different placeholder), never the
        // capture placeholder, so nothing is dropped for them.
        val messages = listOf(message("m1", "user").copy(content = "从相册导入的题目"))

        assertThat(detailVisibleMessages(messages).map { it.id }).containsExactly("m1")
    }
}
