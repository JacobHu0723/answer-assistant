package com.jacob.answerassistant.overlay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.overlay.ui.DRAG_HINT_BUBBLE_TAG
import com.jacob.answerassistant.overlay.ui.DRAG_HINT_TAIL_TAG
import com.jacob.answerassistant.overlay.ui.DragHintContent
import com.jacob.answerassistant.overlay.ui.PANEL_DRAG_HINT_TAG
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.sqrt

/**
 * Geometry of the one-shot 按住顶部拖动 hint, measured on the JVM.
 *
 * The bubble sits in its own overlay window above the panel, so its shape is pure layout: a
 * bubble and a rotated square. Robolectric can measure that without the device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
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
    fun the_tail_is_centred_on_the_bubble_bottom_edge() {
        // `.drag-hint::after { width: 12px; height: 12px; bottom: -6px; rotate(45deg) }`: the
        // square's centre lands on the bubble's bottom edge, so the visible tip is a diamond that
        // reaches half a diagonal (6√2 ≈ 8.49dp) below it and the same distance back behind it.
        compose.setContent {
            AnswerTheme { DragHintContent(visible = true) }
        }

        val bubble = compose.onNodeWithTag(DRAG_HINT_BUBBLE_TAG).getUnclippedBoundsInRoot()
        val tail = compose.onNodeWithTag(DRAG_HINT_TAIL_TAG).getUnclippedBoundsInRoot()

        val halfDiagonal = 6f * sqrt(2f)
        val bubbleBottom = bubble.bottom.value

        assertEquals(
            "the tail must reach half a diagonal below the bubble",
            halfDiagonal,
            tail.bottom.value - bubbleBottom,
            0.5f,
        )
        assertEquals(
            "the tail must start half a diagonal above the bubble's bottom edge",
            halfDiagonal,
            bubbleBottom - tail.top.value,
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
