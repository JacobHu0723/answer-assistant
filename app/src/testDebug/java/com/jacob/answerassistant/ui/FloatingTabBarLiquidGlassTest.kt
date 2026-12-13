package com.jacob.answerassistant.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.jacob.answerassistant.designsystem.component.FloatingTabBar
import com.jacob.answerassistant.designsystem.component.MeshBackground
import com.jacob.answerassistant.designsystem.component.TabItem
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.designsystem.theme.LocalAppColors
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h873dp-xxhdpi")
class FloatingTabBarLiquidGlassTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun switching_tabs_updates_selection_in_light_and_dark_themes() {
        var selected by mutableStateOf("launch")
        var dark by mutableStateOf(false)

        composeRule.setContent {
            AnswerTheme(darkTheme = dark) {
                val hazeState = remember { HazeState() }
                val meshBase = LocalAppColors.current.meshBase
                val tabBarHaze = Modifier.hazeChild(state = hazeState) {
                    backgroundColor = meshBase
                    blurRadius = 24.dp
                    noiseFactor = 0.04f
                    tints = listOf(HazeTint(Color(0xFFFFFAF8).copy(alpha = 0.26f)))
                    fallbackTint = HazeTint(Color.Transparent)
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    MeshBackground(modifier = Modifier.haze(hazeState)) {}
                    FloatingTabBar(
                        items = TestTabs,
                        selectedRoute = selected,
                        onSelect = { selected = it },
                        modifier = Modifier.align(Alignment.BottomCenter),
                        glassModifier = tabBarHaze,
                    )
                }
            }
        }

        composeRule.onNodeWithTag("tab_launch").assertIsSelected()
        composeRule.onNodeWithTag("tab_history").assertIsNotSelected()
        composeRule.onNodeWithTag("tab_settings").assertIsNotSelected()

        composeRule.onNodeWithTag("tab_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_settings").assertIsSelected()
        composeRule.onNodeWithTag("tab_launch").assertIsNotSelected()

        dark = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_history").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_history").assertIsSelected()
        TestTabs.forEach { tab ->
            composeRule.onNodeWithText(tab.label).assertIsDisplayed()
        }
    }
}

private val TestTabs = listOf(
    TabItem(route = "launch", label = "识屏", icon = AnswerIcons.Scan),
    TabItem(route = "history", label = "历史", icon = AnswerIcons.Clock),
    TabItem(route = "settings", label = "设置", icon = AnswerIcons.Gear),
)
