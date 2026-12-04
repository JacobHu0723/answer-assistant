package com.jacob.answerassistant.overlay

import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.overlay.ui.EDGE_ARROW_TAG
import com.jacob.answerassistant.overlay.ui.EdgeArrowContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EdgeArrowContentTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun the_arrow_matches_the_prototype_size() {
        // `.edge-arrow { width: 42px; height: 58px }`.
        compose.setContent {
            AnswerTheme {
                EdgeArrowContent(side = DockSide.Left, width = 42.dp, onExpand = {})
            }
        }

        compose.onNodeWithTag(EDGE_ARROW_TAG).assertWidthIsEqualTo(42.dp)
        compose.onNodeWithTag(EDGE_ARROW_TAG).assertHeightIsEqualTo(58.dp)
    }

    @Test
    fun the_arrow_stretches_to_the_pulled_width() {
        // Pulling inward widens the docked tab from 42dp toward 98dp.
        compose.setContent {
            AnswerTheme {
                EdgeArrowContent(side = DockSide.Left, width = 80.dp, onExpand = {})
            }
        }

        compose.onNodeWithTag(EDGE_ARROW_TAG).assertWidthIsEqualTo(80.dp)
    }

    @Test
    fun tapping_the_arrow_expands_the_docked_window() {
        var expands = 0
        compose.setContent {
            AnswerTheme {
                EdgeArrowContent(side = DockSide.Right, width = 42.dp, onExpand = { expands++ })
            }
        }

        compose.onNodeWithTag(EDGE_ARROW_TAG).performClick()

        assertEquals(1, expands)
    }
}
