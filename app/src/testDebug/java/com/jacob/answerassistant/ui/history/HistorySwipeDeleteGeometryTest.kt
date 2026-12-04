package com.jacob.answerassistant.ui.history

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Geometry of the swipe-to-delete row, measured on the JVM.
 *
 * The prototype's `.swipe-delete` is `top: 0; bottom: 0` inside the card's `overflow: hidden`, so
 * the red block is as tall as the row and its right corners inherit the card's 24px radius. The
 * Compose port sized it with `fillMaxHeight()`, which resolves against the row's *incoming*
 * constraint — and that row is wrap-content, so the height is unbounded and the column collapsed
 * to its own content (161px against a 329px card on device).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class HistorySwipeDeleteGeometryTest {

    @get:Rule
    val compose = createComposeRule()

    private fun session(id: String) = SessionEntity(
        id = id,
        createdAt = 0L,
        updatedAt = 1_700_000_000_000L,
        source = "screen",
        imagePath = "history/$id.webp",
        title = "答案：A",
        modelId = "model",
    )

    @Test
    fun the_delete_action_matches_the_card_height() {
        compose.setContent {
            AnswerTheme {
                HistoryScreen(sessions = listOf(session("s1")))
            }
        }

        // The action is laid out underneath the card whether or not the row has been swiped, so
        // its box can be measured without a gesture.
        val card = compose.onNodeWithTag(historyCardTag("s1")).getUnclippedBoundsInRoot()
        val action = compose.onNodeWithTag(historyDeleteTag("s1")).getUnclippedBoundsInRoot()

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
        assertEquals(
            "the delete action must be 92dp wide",
            92f,
            action.right.value - action.left.value,
            0.5f,
        )
    }
}
