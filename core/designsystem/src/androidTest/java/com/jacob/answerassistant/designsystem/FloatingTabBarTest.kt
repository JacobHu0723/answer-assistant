package com.jacob.answerassistant.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jacob.answerassistant.designsystem.component.FloatingTabBar
import com.jacob.answerassistant.designsystem.component.TabItem
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FloatingTabBarTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun selecting_history_invokes_callback() {
        var selected: String? = null
        compose.setContent {
            AnswerTheme {
                FloatingTabBar(items = DemoTabs, selectedRoute = "launch", onSelect = { selected = it })
            }
        }

        compose.onNodeWithTag("tab_history").performClick()

        assertEquals("history", selected)
    }

    @Test
    fun collapsed_hides_labels_and_still_selects_a_tab() {
        var selected: String? = null
        compose.setContent {
            AnswerTheme {
                FloatingTabBar(
                    items = DemoTabs,
                    selectedRoute = "launch",
                    onSelect = { selected = it },
                    collapsed = true,
                )
            }
        }

        DemoTabs.forEach { item ->
            compose.onNodeWithText(item.label).assertDoesNotExist()
            // Accessibility survives through the icon's content description.
            compose.onNodeWithContentDescription(item.label).assertExists()
        }

        compose.onNodeWithTag("tab_history").performClick()

        assertEquals("history", selected)
    }
}

private val DemoTabs = listOf(
    TabItem(route = "launch", label = "识屏", icon = Icons.Filled.Search),
    TabItem(route = "history", label = "历史", icon = Icons.Filled.DateRange),
    TabItem(route = "settings", label = "设置", icon = Icons.Filled.Settings),
)
