package com.jacob.answerassistant.overlay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.overlay.ui.DRAG_HINT_BUBBLE_TAG
import com.jacob.answerassistant.overlay.ui.DRAG_HINT_TAIL_TAG
import com.jacob.answerassistant.overlay.ui.DragHintContent
import com.jacob.answerassistant.overlay.ui.PANEL_DRAG_HINT_TAG
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DragHintContentTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun the_bubble_shows_the_prototype_copy_while_visible() {
        compose.setContent {
            AnswerTheme { DragHintContent(visible = true) }
        }

        compose.onNodeWithTag(PANEL_DRAG_HINT_TAG).assertIsDisplayed()
        compose.onNodeWithText("按住顶部拖动，拖到边缘即可隐藏").assertIsDisplayed()
    }

    @Test
    fun hiding_the_bubble_takes_it_off_screen() {
        var visible by mutableStateOf(true)
        compose.setContent {
            AnswerTheme { DragHintContent(visible = visible) }
        }

        compose.onNodeWithTag(PANEL_DRAG_HINT_TAG).assertIsDisplayed()

        visible = false
        compose.waitForIdle()

        compose.onNodeWithTag(PANEL_DRAG_HINT_TAG).assertDoesNotExist()
    }

    @Test
    fun the_tail_overlaps_the_bubble_by_half_its_height() {
        // `.drag-hint::after { bottom: -6px; width: 12px; height: 12px; rotate(45deg) }`: a 12dp
        // square pinned 6dp below the bubble's bottom edge. Half of it hides behind the bubble, so
        // the visible tip is a ~6dp diamond instead of a 12dp block added to the bubble's flow.
        compose.setContent {
            AnswerTheme { DragHintContent(visible = true) }
        }

        val bubble = compose.onNodeWithTag(DRAG_HINT_BUBBLE_TAG).getUnclippedBoundsInRoot()
        val tail = compose.onNodeWithTag(DRAG_HINT_TAIL_TAG).getUnclippedBoundsInRoot()

        val overlap = bubble.bottom.value - tail.top.value
        assertEquals("the tail must tuck 6dp behind the bubble", 6f, overlap, 0.5f)
        assertEquals(
            "the tail must sit below the bubble, not above it",
            6f,
            tail.bottom.value - bubble.bottom.value,
            0.5f,
        )
        assertEquals(
            "the tail must be centred on the bubble",
            (bubble.left.value + bubble.right.value) / 2f,
            (tail.left.value + tail.right.value) / 2f,
            0.5f,
        )
    }
}
