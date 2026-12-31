package com.jacob.answerassistant.ui.launch

import android.graphics.Bitmap
import android.view.View
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.core.view.drawToBitmap
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.designsystem.component.FloatingTabBar
import com.jacob.answerassistant.designsystem.component.MeshBackground
import com.jacob.answerassistant.designsystem.component.TabItem
import com.jacob.answerassistant.designsystem.icon.AnswerIcons
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LaunchLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w392dp-h812dp-xhdpi")
    fun regular_home_actions_fit_above_navigation() = verifyLayout(false)

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w320dp-h580dp-xhdpi")
    fun compact_home_keeps_all_actions_and_permission_labels_readable() = verifyLayout(true)

    private fun verifyLayout(dark: Boolean) {
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            AnswerTheme(darkTheme = dark) {
                MeshBackground {
                    LaunchImportScreen()
                    FloatingTabBar(
                        listOf(
                            TabItem("launch", "识屏", AnswerIcons.ScanFrame, AnswerIcons.ScanFilled),
                            TabItem("history", "历史", AnswerIcons.Clock, AnswerIcons.ClockFilled),
                            TabItem("settings", "设置", AnswerIcons.Gear, AnswerIcons.GearFilled),
                        ),
                        selectedRoute = "launch", onSelect = {},
                        modifier = Modifier.align(Alignment.BottomCenter).testTag("nav"),
                    )
                }
            }
        }
        compose.waitForIdle()
        if (System.getenv("FEEDBACK_TEST_PREVIEWS") == "1") {
            val dir = File("build/feedback-test").apply { mkdirs() }
            val bitmap = compose.runOnIdle { view.drawToBitmap() }
            val name = if (dark) "home-narrow.png" else "home.png"
            File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val nav = compose.onNodeWithTag("nav").fetchSemanticsNode().boundsInRoot
        val actions = listOf(LAUNCH_RUN_TAG, LAUNCH_CAMERA_TAG, LAUNCH_IMPORT_TAG)
            .map { compose.onNodeWithTag(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        assertThat(actions.last().bottom).isAtMost(nav.top)
        assertThat(actions.map { it.width }.distinct()).hasSize(1)
        assertThat(actions[1].top - actions[0].bottom).isWithin(1f).of(actions[2].top - actions[1].bottom)
        val permissions = compose.onNodeWithTag(LAUNCH_PERMISSION_STRIP_TAG).fetchSemanticsNode().boundsInRoot
        assertThat(permissions.bottom).isAtMost(nav.top)
        for (label in listOf("悬浮窗", "通知", "电池优化")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            assertThat(layout.getLineEnd(0)).isEqualTo(label.length)
            check(!layout.hasVisualOverflow) {
                "$label overflow width=${layout.didOverflowWidth}, height=${layout.didOverflowHeight}, " +
                    "layout=${layout.size}, paragraph=${layout.multiParagraph.width} x ${layout.multiParagraph.height}, " +
                    "right=${layout.getLineRight(0)}, bottom=${layout.getLineBottom(0)}"
            }
        }
        if (dark) {
            compose.onNodeWithContentDescription("使用提示").assertIsDisplayed().performClick()
            compose.onNodeWithText("拍题和相册导入无需录屏", substring = true).assertIsDisplayed()
            compose.onNodeWithText("关闭").performClick()
        } else {
            val body = compose.onNodeWithText("拍题和相册导入无需录屏", substring = true).assertIsDisplayed()
            assertThat(body.fetchSemanticsNode().boundsInRoot.bottom).isAtMost(nav.top)
        }
    }
}
