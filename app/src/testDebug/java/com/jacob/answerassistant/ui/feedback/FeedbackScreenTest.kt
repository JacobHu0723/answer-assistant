package com.jacob.answerassistant.ui.feedback

import android.graphics.Bitmap
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.drawToBitmap
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.designsystem.component.MeshBackground
import com.jacob.answerassistant.designsystem.theme.AnswerTheme
import com.jacob.answerassistant.ui.settings.SettingsScreen
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w392dp-h860dp-xhdpi")
class FeedbackScreenTest {
    @get:Rule val compose = createComposeRule()
    private var state by mutableStateOf(FeedbackState())
    private val receipt = FeedbackReceipt(17, FeedbackKind.Idea, 1761960000000L)
    private var opened: FeedbackReceipt? = null
    private var picks = 0
    private var sends = 0
    private var backs = 0
    private lateinit var view: View

    private fun show(dark: Boolean = false) {
        compose.setContent {
            view = LocalView.current
            AnswerTheme(darkTheme = dark) {
                MeshBackground {
                    FeedbackContent(
                        state, device = "识题助手 0.2.0 · Android 14 · Pixel 8",
                        onEdit = { state = it }, onSubmit = { sends++ }, onPick = { picks++ },
                        onBack = { backs++ }, onOpen = { opened = it },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun preview(name: String) {
        if (System.getenv("FEEDBACK_TEST_PREVIEWS") != "1") return
        val dir = File("build/feedback-test").apply { mkdirs() }
        val bitmap = compose.runOnIdle { view.drawToBitmap() }
        File(dir, name + ".png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun settings_row_opens_feedback() {
        var clicks = 0
        compose.setContent { AnswerTheme { SettingsScreen(onFeedback = { clicks++ }) } }
        compose.onNodeWithText("问题反馈").performScrollTo().assertIsDisplayed().performClick()
        assertThat(clicks).isEqualTo(1)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun balanced_header_and_categories_and_explicit_consent() {
        show()
        val center = compose.onNodeWithText("问题反馈").fetchSemanticsNode().boundsInRoot.center.x
        val left = compose.onNodeWithContentDescription("返回").fetchSemanticsNode().boundsInRoot.center.x
        val right = compose.onNodeWithContentDescription("我的反馈").fetchSemanticsNode().boundsInRoot.center.x
        assertThat(center - left).isWithin(1f).of(right - center)
        val tiles = FeedbackKind.entries.map { compose.onNodeWithText(it.label).fetchSemanticsNode().boundsInRoot }
        assertThat(tiles.map { it.height }.distinct()).hasSize(1)
        assertThat(tiles.maxOf { it.width } - tiles.minOf { it.width }).isAtMost(1f)
        compose.onNodeWithText("问题").assertIsSelected()
        val send = compose.onNodeWithText("提交").assertIsNotEnabled()
        compose.onNodeWithText("匿名提交").assertDoesNotExist()
        preview("light")
        compose.onNodeWithText("建议").performClick().assertIsSelected()
        compose.onNodeWithTag("feedback_text").performTextInput("希望可以在深色模式下调整字号")
        send.assertIsNotEnabled()
        val consent = compose.onNodeWithTag("feedback_consent").assertIsOff()
        consent.performClick().assertIsOn()
        send.assertIsEnabled()
        compose.onNodeWithText("附带设备信息").performClick()
        assertThat(state.includeDevice).isTrue()
        consent.assertIsOff()
        consent.performClick()
        send.performScrollTo().assertIsEnabled().performClick()
        assertThat(sends).isEqualTo(1)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34], qualifiers = "zh-rCN-w320dp-h580dp-xhdpi")
    fun narrow_dark_form_supports_preview_removal_and_disclosure() {
        val bitmap = Bitmap.createBitmap(128, 100, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.rgb(222, 181, 194))
        state = FeedbackState(text = "深色模式下拍题按钮文字显示不全", image = feedbackJpeg(bitmap))
        show(dark = true)
        compose.onNodeWithText("同意在 GitHub 公开反馈和图片").assertIsDisplayed()
        compose.onNodeWithText("图片保留 90 天", substring = true).assertIsDisplayed()
        compose.onNodeWithText("提交").assertIsDisplayed()
        val thumb = compose.onNodeWithContentDescription("预览待提交的图片").fetchSemanticsNode().boundsInRoot
        compose.waitUntil(6000) {
            val pixel = compose.runOnIdle { view.drawToBitmap().getPixel(thumb.center.x.toInt(), thumb.center.y.toInt()) }
            android.graphics.Color.red(pixel) > 180 && android.graphics.Color.green(pixel) > 150
        }
        preview("dark-narrow")
        compose.onNodeWithContentDescription("预览待提交的图片").performScrollTo().performClick()
        compose.onNodeWithContentDescription("完整图片").assertExists()
        compose.onNodeWithContentDescription("关闭预览").performClick()
        compose.onNodeWithContentDescription("移除图片").performClick()
        compose.onNodeWithTag("feedback_consent").assertIsOff()
        compose.onNodeWithText("添加图片").performClick()
        assertThat(picks).isEqualTo(1)
        assertThat(state.image).isNull()
        compose.onNodeWithTag("feedback_text").assertTextContains(state.text)
        compose.onNodeWithText("提交").performScrollTo().assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun history_motion_runs_in_both_directions_without_resetting_the_form() {
        state = FeedbackState(text = "返回时还在", accepted = true, includeDevice = true)
        show()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithContentDescription("我的反馈").performClick()
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("feedback_text").assertExists()
        compose.onNodeWithText("还没有反馈").assertExists()
        compose.mainClock.advanceTimeBy(320)
        compose.onNodeWithTag("feedback_text").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithTag("feedback_text").assertExists()
        compose.onNodeWithText("还没有反馈").assertExists()
        compose.mainClock.advanceTimeBy(320)
        compose.onNodeWithText("还没有反馈").assertDoesNotExist()
        compose.onNodeWithTag("feedback_text").assertTextContains("返回时还在")
        compose.onNodeWithTag("feedback_consent").assertIsOn()
        compose.onNodeWithText("提交").assertIsEnabled()
        assertThat(backs).isEqualTo(0)
        assertThat(sends).isEqualTo(0)
    }

    @Test
    fun history_preserves_the_draft_and_only_opens_a_receipt_on_explicit_tap() {
        state = FeedbackState(history = listOf(receipt), text = "我的新建议")
        show()
        compose.onNodeWithContentDescription("我的反馈").performClick()
        assertThat(opened).isNull()
        compose.onNodeWithText("建议  #17").performClick()
        assertThat(opened).isEqualTo(receipt)
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithTag("feedback_text").assertTextContains("我的新建议")
        assertThat(backs).isEqualTo(0)
        compose.onNodeWithContentDescription("返回").performClick()
        assertThat(backs).isEqualTo(1)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun success_shows_a_real_number_and_a_fresh_draft_does_not_reuse_consent() {
        state = FeedbackState(receipt = receipt, history = listOf(receipt))
        show(dark = true)
        compose.onNodeWithText("GitHub Issue #17").assertIsDisplayed()
        preview("success")
        compose.onNodeWithText("查看进度").performClick()
        assertThat(opened).isEqualTo(receipt)
        compose.onNodeWithText("再写一条").performClick()
        compose.onNodeWithTag("feedback_consent").assertIsOff()
        assertThat(state.history).containsExactly(receipt)
        assertThat(state.receipt).isNull()
    }

    @Test
    fun empty_history_and_busy_state_never_create_extra_requests() {
        show()
        compose.onNodeWithContentDescription("我的反馈").performClick()
        compose.onNodeWithText("还没有反馈").assertIsDisplayed()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.runOnIdle { state = FeedbackState(text = "test", submitting = true, accepted = true) }
        compose.onNodeWithText("提交中…").assertIsNotEnabled()
        compose.onNodeWithText("添加图片").assertIsNotEnabled()
        compose.onNodeWithContentDescription("返回").performClick()
        assertThat(backs).isEqualTo(0)
        assertThat(sends).isEqualTo(0)
    }
}
