package com.jacob.answerassistant.ui.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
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
    fun swiping_a_card_left_reveals_the_delete_action() {
        // The prototype's `initHistoryGestures`: a left swipe only slides the content aside and
        // uncovers `.swipe-delete`; the record goes away when that action is tapped.
        val deleted = mutableListOf<String>()
        composeRule.setContent {
            HistoryScreen(
                sessions = listOf(session("s1", "答案：A")),
                onDelete = { deleted += it },
            )
        }

        composeRule.onNodeWithTag(historyCardTag("s1")).performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertEquals("a swipe must not delete on its own", emptyList<String>(), deleted)
        composeRule.onNodeWithTag(historyDeleteTag("s1")).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("s1"), deleted)
    }

    @Test
    fun the_revealed_delete_action_spans_the_full_card_height() {
        // The prototype's `.swipe-delete` is `top: 0; bottom: 0` inside the card's `overflow:
        // hidden`, so it is as tall as the row and inherits the card's 24px radius on its right
        // corners. `fillMaxHeight()` inside the row's wrap-content Box resolves against the
        // incoming max constraint instead, which left a short, square-cornered red block.
        composeRule.setContent {
            HistoryScreen(sessions = listOf(session("s1", "答案：A")))
        }

        composeRule.onNodeWithTag(historyCardTag("s1")).performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        val card = composeRule.onNodeWithTag(historyCardTag("s1")).getUnclippedBoundsInRoot()
        val action = composeRule.onNodeWithTag(historyDeleteTag("s1")).getUnclippedBoundsInRoot()

        assertEquals(
            "the delete action must reach the card's top edge",
            card.top.value,
            action.top.value,
            0.5f,
        )
        assertEquals(
            "the delete action must reach the card's bottom edge",
            card.bottom.value,
            action.bottom.value,
            0.5f,
        )
    }

    @Test
    fun the_clear_button_asks_for_confirmation_before_clearing() {
        // The prototype puts 「清空历史记录」 behind a scrim dialog that names the count and size,
        // so a stray tap can never wipe the history.
        var clears = 0
        composeRule.setContent {
            HistoryScreen(
                sessions = listOf(session("s1", "答案：A")),
                usage = HistoryUsage(sessionCount = 1, bytes = 8_400_000L),
                onClearAll = { clears++ },
            )
        }

        composeRule.onNodeWithTag(HISTORY_CLEAR_TAG).performClick()
        composeRule.onNodeWithTag(HISTORY_CLEAR_DIALOG_TAG).assertIsDisplayed()
        assertEquals("opening the dialog must not clear anything", 0, clears)

        composeRule.onNodeWithText("清空", substring = false).performClick()
        composeRule.waitForIdle()

        assertEquals(1, clears)
        composeRule.onNodeWithTag(HISTORY_CLEAR_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun cancelling_the_clear_dialog_keeps_the_history() {
        var clears = 0
        composeRule.setContent {
            HistoryScreen(
                sessions = listOf(session("s1", "答案：A")),
                onClearAll = { clears++ },
            )
        }

        composeRule.onNodeWithTag(HISTORY_CLEAR_TAG).performClick()
        composeRule.onNodeWithText("取消").performClick()
        composeRule.waitForIdle()

        assertEquals(0, clears)
        composeRule.onNodeWithTag(HISTORY_CLEAR_DIALOG_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(historyCardTag("s1")).assertIsDisplayed()
    }
}
