package com.jacob.answerassistant.ui.history

import android.content.ClipboardManager
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.session.SessionState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Compose behavior of the session detail screen with sample data (R47): copy-all content,
 * follow-up/stop/regenerate actions, collapsed thinking, and session-scoped error filtering.
 */
@RunWith(AndroidJUnit4::class)
class SessionDetailScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun session(id: String = "s1", title: String = "答案：5") = SessionEntity(
        id = id,
        createdAt = 0L,
        updatedAt = 1_700_000_000_000L,
        source = "screen",
        imagePath = "history/$id.webp",
        title = title,
        modelId = "model",
    )

    private fun message(
        id: String,
        role: String,
        content: String,
        reasoning: String? = null,
        status: String = "done",
    ) = MessageEntity(
        id = id,
        sessionId = "s1",
        role = role,
        content = content,
        reasoning = reasoning,
        modelId = null,
        status = status,
        createdAt = 0L,
    )

    private val conversation = listOf(
        message("m1", "user", "求斜边长度"),
        message("m2", "assistant", "**答案：** 5", reasoning = "利用勾股定理"),
    )

    private fun setDetail(
        session: SessionEntity? = session(),
        messages: List<MessageEntity> = conversation,
        state: SessionState = SessionState.Idle,
        actionRejected: Boolean = false,
        onDelete: () -> Unit = {},
    ) {
        composeRule.setContent {
            SessionDetailScreen(
                session = session,
                messages = messages,
                state = state,
                isLoaded = true,
                actionRejected = actionRejected,
                onBack = {},
                onSend = {},
                onStop = {},
                onRegenerate = {},
                onDelete = onDelete,
            )
        }
    }

    @Test
    fun reopening_a_failed_answer_shows_the_incomplete_status() {
        setDetail(messages = listOf(message("m2", "assistant", "部分回答", status = "error")))
        val label = composeRule.onNodeWithText("回答未完成").performScrollTo().assertIsDisplayed()
        // Only sample the warning label. Both light and dark palettes use red ink.
        val pixels = label.captureToImage().toPixelMap()
        val redInk = (0 until pixels.height).any { y ->
            (0 until pixels.width).any { x ->
                val color = pixels[x, y]
                color.red - maxOf(color.green, color.blue) > 0.25f
            }
        }
        assertTrue("The incomplete answer warning must be visibly red", redInk)
    }

    @Test
    fun delete_opens_a_confirmation_dialog() {
        setDetail()

        composeRule.onNodeWithTag(DETAIL_DELETE_TAG).assertIsDisplayed().performClick()

        composeRule.onNodeWithText("删除这条记录？").assertIsDisplayed()
        composeRule.onNodeWithTag(DETAIL_DELETE_CANCEL_TAG).assertIsDisplayed()
    }

    @Test
    fun confirming_delete_calls_the_callback_once() {
        var deletes = 0
        setDetail(onDelete = { deletes++ })

        composeRule.onNodeWithTag(DETAIL_DELETE_TAG).performClick()
        composeRule.onNodeWithTag(DETAIL_DELETE_CONFIRM_TAG).performClick()

        assertEquals(1, deletes)
    }

    @Test
    fun cancelling_delete_keeps_the_session() {
        var deletes = 0
        setDetail(onDelete = { deletes++ })

        composeRule.onNodeWithTag(DETAIL_DELETE_TAG).performClick()
        composeRule.onNodeWithTag(DETAIL_DELETE_CANCEL_TAG).performClick()

        assertEquals(0, deletes)
    }

    @Test
    fun copy_all_contains_the_markdown_conversation() {
        setDetail()

        composeRule.onNodeWithTag(DETAIL_COPY_TAG).performScrollTo().performClick()
        composeRule.waitForIdle()

        val clipboard = InstrumentationRegistry.getInstrumentation()
            .targetContext
            .getSystemService(ClipboardManager::class.java)
        val copied = composeRule.runOnUiThread {
            clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        }

        assertTrue(copied, copied.contains("**问：** 求斜边长度"))
        assertTrue(copied, copied.contains("**答案：** 5"))
    }

    @Test
    fun send_reports_the_typed_follow_up() {
        val sent = mutableListOf<String>()
        composeRule.setContent {
            SessionDetailScreen(
                session = session(),
                messages = conversation,
                state = SessionState.Idle,
                isLoaded = true,
                onBack = {},
                onSend = { sent += it },
                onStop = {},
                onRegenerate = {},
            )
        }

        composeRule.onNodeWithTag(DETAIL_INPUT_TAG).performTextInput("为什么是 5？")
        composeRule.onNodeWithTag(DETAIL_SEND_TAG).performClick()

        assertEquals(listOf("为什么是 5？"), sent)
    }

    @Test
    fun stop_fires_while_streaming() {
        var stops = 0
        composeRule.setContent {
            SessionDetailScreen(
                session = session(),
                messages = conversation,
                state = SessionState.Streaming("s1", "", ""),
                isLoaded = true,
                onBack = {},
                onSend = {},
                onStop = { stops++ },
                onRegenerate = {},
            )
        }

        composeRule.onNodeWithTag(DETAIL_STOP_TAG).performClick()

        assertEquals(1, stops)
    }

    @Test
    fun regenerate_fires_when_the_last_message_is_an_assistant_answer() {
        var regenerations = 0
        composeRule.setContent {
            SessionDetailScreen(
                session = session(),
                messages = conversation,
                state = SessionState.Idle,
                isLoaded = true,
                onBack = {},
                onSend = {},
                onStop = {},
                onRegenerate = { regenerations++ },
            )
        }

        composeRule.onNodeWithTag(DETAIL_REGENERATE_TAG).performScrollTo().performClick()

        assertEquals(1, regenerations)
    }

    @Test
    fun thinking_is_collapsed_by_default_and_expands_on_tap() {
        setDetail()

        composeRule.onNodeWithText("利用勾股定理").assertDoesNotExist()

        composeRule.onNodeWithText("思考过程").performScrollTo().performClick()

        composeRule.onNodeWithText("利用勾股定理").assertIsDisplayed()
    }

    @Test
    fun stopped_assistant_message_shows_the_stopped_label() {
        setDetail(
            messages = listOf(
                message("m1", "user", "求斜边长度"),
                message("m2", "assistant", "**答案：** 5", status = "stopped"),
            ),
        )

        composeRule.onNodeWithText("已停止").assertExists()
    }

    @Test
    fun stopped_while_thinking_still_shows_the_stopped_label() {
        // Stopping before any answer text arrives leaves an empty-content stopped row; the
        // label must still appear under the thinking card (Spec §10.5, T18g).
        setDetail(
            messages = listOf(
                message("m1", "user", "求斜边长度"),
                message("m2", "assistant", "", reasoning = "利用勾股定理", status = "stopped"),
            ),
        )

        composeRule.onNodeWithText("已停止").assertExists()
    }

    @Test
    fun empty_session_id_error_is_ignored() {
        setDetail(state = SessionState.Error("", "录屏权限被拒绝", AiErrorKind.UNKNOWN))

        composeRule.onNodeWithText("录屏权限被拒绝").assertDoesNotExist()
    }

    @Test
    fun matching_session_id_error_is_shown() {
        setDetail(state = SessionState.Error("s1", "模型调用失败", AiErrorKind.SERVER))

        composeRule.onNodeWithText("模型调用失败").assertIsDisplayed()
    }

    @Test
    fun retry_is_hidden_when_the_last_message_is_not_an_assistant_answer() {
        // A setup failure (for example a failed user insert) has no assistant message to
        // regenerate, so only the message and the settings action are offered (T18 review F4).
        setDetail(
            messages = listOf(message("m1", "user", "求斜边长度")),
            state = SessionState.Error("s1", "模型调用失败", AiErrorKind.AUTH),
        )

        composeRule.onNodeWithText("模型调用失败").assertIsDisplayed()
        composeRule.onNodeWithTag(DETAIL_ERROR_RETRY_TAG).assertDoesNotExist()
        composeRule.onNodeWithTag(DETAIL_ERROR_SETTINGS_TAG).assertIsDisplayed()
    }

    @Test
    fun not_loaded_screen_disables_the_input() {
        composeRule.setContent {
            SessionDetailScreen(
                session = null,
                messages = emptyList(),
                state = SessionState.Idle,
                isLoaded = false,
                onBack = {},
                onSend = {},
                onStop = {},
                onRegenerate = {},
            )
        }

        composeRule.onNodeWithTag(DETAIL_INPUT_TAG).assertIsNotEnabled()
        composeRule.onNodeWithTag(DETAIL_SEND_TAG).assertIsNotEnabled()
        // Regenerate lives in the answer card's footer, so a session with no messages has none.
        composeRule.onNodeWithTag(DETAIL_REGENERATE_TAG).assertDoesNotExist()
    }

    @Test
    fun busy_message_is_shown_when_an_action_was_rejected() {
        setDetail(actionRejected = true)

        composeRule.onNodeWithTag(DETAIL_BUSY_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("另一道题正在作答，请稍后再试").assertIsDisplayed()
    }

    @Test
    fun a_missing_original_image_shows_the_deleted_row_instead_of_the_expand_control() {
        setDetail(session = session().copy(imagePath = "missing/does-not-exist.webp"))

        composeRule.onNodeWithTag(DETAIL_IMAGE_MISSING_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("原图已删除").assertIsDisplayed()
        composeRule.onNodeWithTag(DETAIL_IMAGE_ZOOM_TAG).assertDoesNotExist()
    }

    @Test
    fun an_existing_original_image_keeps_the_expand_control() {
        val image = File(
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
            "detail-original.webp",
        )
        image.writeBytes(byteArrayOf(0))
        try {
            setDetail(session = session().copy(imagePath = image.absolutePath))

            composeRule.onNodeWithTag(DETAIL_IMAGE_MISSING_TAG).assertDoesNotExist()
            composeRule.onNodeWithTag(DETAIL_IMAGE_ZOOM_TAG).assertIsDisplayed()
        } finally {
            image.delete()
        }
    }

    @Test
    fun send_and_regenerate_controls_keep_their_tags() {
        setDetail()

        composeRule.onNodeWithTag(DETAIL_SEND_TAG).assertExists()
        composeRule.onNodeWithTag(DETAIL_REGENERATE_TAG).assertExists()
    }

    @Test
    fun the_meta_row_shows_the_turn_count_without_a_provider_chip() {
        setDetail(session = session().copy(modelId = "deepseek-flash"))

        composeRule.onNodeWithTag(DETAIL_META_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("· 1 轮对话").assertIsDisplayed()
        composeRule.onNodeWithText("DeepSeek").assertDoesNotExist()
    }
}
