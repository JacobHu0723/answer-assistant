package com.jacob.answerassistant.ui.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jacob.answerassistant.data.db.SessionEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Compose behavior of the history tab with sample data (R46). */
@RunWith(AndroidJUnit4::class)
class HistoryScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun session(id: String, title: String) = SessionEntity(
        id = id,
        createdAt = 0L,
        updatedAt = 1_700_000_000_000L,
        source = "screen",
        imagePath = "history/$id.webp",
        title = title,
        modelId = "model",
    )

    @Test
    fun empty_state_offers_a_capture_action() {
        var goCaptureCalls = 0
        composeRule.setContent {
            HistoryScreen(
                sessions = emptyList(),
                onGoCapture = { goCaptureCalls++ },
            )
        }

        composeRule.onNodeWithText("还没有历史记录").assertIsDisplayed()
        composeRule.onNodeWithTag(HISTORY_GO_CAPTURE_TAG).assertIsDisplayed().performClick()

        assertEquals(1, goCaptureCalls)
    }

    @Test
    fun cards_show_the_answer_first_line_and_open_detail() {
        var opened: String? = null
        composeRule.setContent {
            HistoryScreen(
                sessions = listOf(session("s1", "答案：A"), session("s2", "另一题")),
                onOpen = { opened = it },
            )
        }

        composeRule.onNodeWithText("答案：A").assertIsDisplayed()
        composeRule.onNodeWithText("另一题").assertIsDisplayed()
        composeRule.onNodeWithTag(historyCardTag("s1")).performClick()

        assertEquals("s1", opened)
    }

    @Test
    fun search_field_reports_the_typed_text() {
        val typed = mutableListOf<String>()
        composeRule.setContent {
            HistoryScreen(
                sessions = listOf(session("s1", "答案：A")),
                onSearch = { typed += it },
            )
        }

        composeRule.onNodeWithTag(HISTORY_SEARCH_TAG).performTextInput("勾股")

        assertTrue(typed.any { it.contains("勾股") })
    }

    @Test
    fun cards_are_grouped_under_date_headers() {
        val zone = ZoneId.systemDefault()
        val now = LocalDate.now().atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        composeRule.setContent {
            HistoryScreen(
                sessions = listOf(
                    session("s1", "今天的答案").copy(updatedAt = now),
                    session("s2", "昨天的答案").copy(updatedAt = now - 86_400_000L),
                ),
                now = now,
            )
        }

        composeRule.onNodeWithText("今天").assertIsDisplayed()
        composeRule.onNodeWithText("昨天").assertIsDisplayed()
        composeRule.onNodeWithText("今天的答案").assertIsDisplayed()
        composeRule.onNodeWithText("昨天的答案").assertIsDisplayed()
    }

    @Test
    fun swiping_a_card_left_deletes_it() {
        val deleted = mutableListOf<String>()
        composeRule.setContent {
            HistoryScreen(
                sessions = listOf(session("s1", "答案：A")),
                onDelete = { deleted += it },
            )
        }

        composeRule.onNodeWithTag(historyCardTag("s1")).performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertEquals(listOf("s1"), deleted)
    }
}
