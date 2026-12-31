package com.jacob.answerassistant.session

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.ai.AiClient
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.ai.ChatMessage
import com.jacob.answerassistant.ai.ChatStreamEvent
import com.jacob.answerassistant.ai.ProviderConfig
import com.jacob.answerassistant.ai.ProviderPresets
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.data.image.ImageStore
import com.jacob.answerassistant.data.repository.SessionStore
import com.jacob.answerassistant.data.secure.ApiKeyStore
import com.jacob.answerassistant.data.settings.AppSettings
import com.jacob.answerassistant.data.settings.SettingsSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionManagerTest {

    private val store = FakeSessionStore()
    private val imageStore = FakeImageStore()
    private val keyStore = FakeApiKeyStore("test-key")
    private val settingsSource = FakeSettingsSource()
    private val imageEncoder = FakeImageEncoder()
    private val aiClient = FakeAiClient()
    private var workScope: CoroutineScope? = null

    @After
    fun tearDown() {
        workScope?.cancel()
    }

    private fun TestScope.newManager(): SessionManager {
        // The manager needs a scope whose tasks advance with the test scheduler;
        // backgroundScope work is not advanced by advanceUntilIdle in this version.
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
        workScope = scope
        return SessionManager(
            aiClient = aiClient,
            sessionStore = store,
            imageStore = imageStore,
            apiKeyStore = keyStore,
            settingsSource = settingsSource,
            imageEncoder = imageEncoder,
            scope = scope,
            promptBuilder = PromptBuilder(),
        )
    }

    private fun bitmap(): Bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)

    private suspend fun lastMessage(sessionId: String): MessageEntity = store.getMessages(sessionId).last()

    @Test
    fun stale_streaming_rows_are_marked_stopped_on_startup() = runTest {
        val session = store.createSession("history/x.webp", "screen", "model", "标题")
        store.addMessage(session.id, "assistant", "中断前的部分", null, "model", "streaming")

        newManager()
        advanceUntilIdle()

        val row = lastMessage(session.id)
        assertThat(row.status).isEqualTo("stopped")
        assertThat(row.content).isEqualTo("中断前的部分")
        assertThat(store.reconcileCalls).isEqualTo(1)
    }

    @Test
    fun a_failing_startup_sweep_is_contained_and_the_next_stream_retries_it() = runTest {
        store.reconcileFailures = 1
        val thread = Thread.currentThread()
        val original = thread.uncaughtExceptionHandler
        val reported = AtomicBoolean(false)
        thread.uncaughtExceptionHandler =
            Thread.UncaughtExceptionHandler { _, _ -> reported.set(true) }
        try {
            val manager = newManager()
            advanceUntilIdle()

            // A failing eager sweep must not escape the application scope.
            assertThat(reported.get()).isFalse()
            assertThat(store.reconcileCalls).isEqualTo(1)

            // The sweep did not complete, so starting a stream retries it and proceeds.
            manager.startCapture(bitmap(), "screen")
            advanceUntilIdle()

            assertThat(store.reconcileCalls).isEqualTo(2)
            assertThat(manager.state.value).isInstanceOf(SessionState.Streaming::class.java)
        } finally {
            thread.uncaughtExceptionHandler = original
        }
    }

    @Test
    fun camera_targets_the_center_on_capture_and_regeneration_and_accepts_a_new_question_number() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "camera")
        advanceUntilIdle()
        val session = store.sessions.values.single()
        assertThat(session.source).isEqualTo("camera")
        assertThat(store.getMessages(session.id).first().content).isEqualTo("请解答照片中央的题目")
        val initial = aiClient.lastMessages
        assertThat(initial.first().content).contains("画面中央")
        assertThat(initial.first().content).contains("【题目】")
        assertThat(initial.first().content).doesNotContain("找出截图中所有题目")
        assertThat(initial[1].imageBase64).isEqualTo("encoded-image")
        imageStore.loadResult = bitmap()
        aiClient.send(ChatStreamEvent.Content("解答"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        assertThat(manager.regenerate(session.id)).isTrue()
        advanceUntilIdle()
        assertThat(aiClient.lastMessages.first().content).isEqualTo(initial.first().content)
        assertThat(aiClient.lastMessages[1].imageBase64).isEqualTo("encoded-image")
        aiClient.send(ChatStreamEvent.Content("新解答"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        assertThat(manager.sendFollowUp("解答第 3 题")).isTrue()
        advanceUntilIdle()
        assertThat(aiClient.lastMessages.first().content).contains("指定题号")
        assertThat(aiClient.lastMessages.last().content).isEqualTo("解答第 3 题")
        assertThat(aiClient.lastMessages[1].imageBase64).isEqualTo("encoded-image")
    }

    @Test
    fun album_keeps_the_original_all_questions_prompt() = runTest {
        newManager().startCapture(bitmap(), "album")
        advanceUntilIdle()
        assertThat(aiClient.lastMessages.first().content).contains("找出截图中所有题目")
    }

    @Test
    fun a_new_stream_waits_for_reconciliation_and_stays_streaming() = runTest {
        val stale = store.createSession("history/old.webp", "screen", "model", "旧")
        store.addMessage(stale.id, "assistant", "旧的部分", null, "model", "streaming")

        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        assertThat(lastMessage(stale.id).status).isEqualTo("stopped")
        val liveSession = store.sessions.values.single { it.id != stale.id }
        assertThat(lastMessage(liveSession.id).status).isEqualTo("streaming")
        assertThat(store.reconcileCalls).isEqualTo(1)
    }

    @Test
    fun clear_waits_for_the_last_write_even_after_an_explicit_stop() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        runCurrent()
        val oldId = store.sessions.keys.single()
        val allowWrite = CompletableDeferred<Unit>()
        store.beforeStopped = { allowWrite.await() }
        manager.stop()
        runCurrent()
        val clearing = launch { manager.clearHistory() }
        runCurrent()
        assertThat(store.sessions).containsKey(oldId)
        assertThat(clearing.isCompleted).isFalse()
        allowWrite.complete(Unit)
        advanceUntilIdle()
        assertThat(clearing.isCompleted).isTrue()
        assertThat(store.sessions).isEmpty()
        assertThat(manager.currentSessionId.value).isNull()
    }

    @Test
    fun a_capture_during_clear_starts_only_after_deletion_and_survives() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        runCurrent()
        val oldId = store.sessions.keys.single()
        val allowClear = CompletableDeferred<Unit>()
        store.beforeClear = { allowClear.await() }
        launch { manager.clearHistory() }
        runCurrent()
        assertThat(aiClient.activeStreams).isEqualTo(0)
        assertThat(manager.sendFollowUp(oldId, "追问")).isFalse()
        assertThat(manager.regenerate(oldId)).isFalse()
        manager.startCapture(bitmap(), "album")
        runCurrent()
        assertThat(imageStore.savedIds).hasSize(1)
        assertThat(aiClient.streamCalls).isEqualTo(1)
        allowClear.complete(Unit)
        advanceUntilIdle()
        val fresh = store.sessions.values.single()
        assertThat(fresh.source).isEqualTo("album")
        assertThat(manager.currentSessionId.value).isEqualTo(fresh.id)
        assertThat(aiClient.activeStreams).isEqualTo(1)
    }

    @Test
    fun failed_clear_releases_the_next_capture_and_propagates_the_error() = runTest {
        val manager = newManager()
        store.beforeClear = { error("clear failed") }
        val failure = runCatching { manager.clearHistory() }.exceptionOrNull()
        assertThat(failure).hasMessageThat().isEqualTo("clear failed")
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        assertThat(aiClient.activeStreams).isEqualTo(1)
    }

    @Test
    fun new_capture_cancels_previous_and_marks_it_stopped() = runTest {
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val previousId = store.sessions.values.single().id

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        assertThat(store.getMessages(previousId).last().status).isEqualTo("stopped")
        assertThat(store.sessions).hasSize(2)
        assertThat(aiClient.activeStreams).isEqualTo(1)
        assertThat(manager.state.value).isInstanceOf(SessionState.Streaming::class.java)
    }

    @Test
    fun cancelled_previous_capture_does_not_publish_error_state() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Streaming
        assertThat(state.sessionId).isEqualTo(store.sessions.values.last().id)
    }

    @Test
    fun follow_up_is_rejected_while_streaming() = runTest {
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        assertThat(manager.sendFollowUp("为什么？")).isFalse()
        assertThat(aiClient.streamCalls).isEqualTo(1)
    }

    @Test
    fun capture_creates_session_messages_and_streaming_state() = runTest {
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val session = store.sessions.values.single()
        assertThat(session.source).isEqualTo("screen")
        assertThat(session.title).isEqualTo("解答中")
        assertThat(session.modelId).isEqualTo(ProviderPresets.deepSeek.model)
        assertThat(imageStore.savedIds).hasSize(1)
        assertThat(manager.currentSessionId.value).isEqualTo(session.id)

        val messages = store.getMessages(session.id)
        assertThat(messages.map { it.role }).containsExactly("user", "assistant").inOrder()
        assertThat(messages[0].content).isEqualTo("请解答截图中的题目")
        assertThat(messages[0].status).isEqualTo("done")
        assertThat(messages[1].content).isEmpty()
        assertThat(messages[1].status).isEqualTo("streaming")

        val state = manager.state.value as SessionState.Streaming
        assertThat(state.sessionId).isEqualTo(session.id)
        assertThat(state.answer).isEmpty()
        assertThat(state.reasoning).isEmpty()

        val prompt = aiClient.lastMessages
        assertThat(prompt.first().role).isEqualTo("system")
        assertThat(prompt[1].content).isEqualTo("请解答截图中的题目")
        assertThat(prompt[1].imageBase64).isEqualTo("encoded-image")
        assertThat(imageEncoder.calls).isEqualTo(1)
        assertThat(aiClient.lastConfig?.id).isEqualTo(ProviderPresets.deepSeek.id)
        assertThat(aiClient.lastApiKey).isEqualTo("test-key")
    }

    @Test
    fun stop_persists_partial_answer_as_stopped() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("部分答案"))
        advanceUntilIdle()

        manager.stop()
        advanceUntilIdle()

        val session = store.sessions.values.single()
        val assistant = lastMessage(session.id)
        assertThat(assistant.status).isEqualTo("stopped")
        assertThat(assistant.content).isEqualTo("部分答案")
        assertThat(manager.state.value).isEqualTo(SessionState.Idle)
        assertThat(aiClient.activeStreams).isEqualTo(0)
    }

    @Test
    fun close_panel_persists_partial_answer_as_stopped() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("半个答案"))
        advanceUntilIdle()

        manager.closePanel()
        advanceUntilIdle()

        val session = store.sessions.values.single()
        assertThat(lastMessage(session.id).status).isEqualTo("stopped")
        assertThat(lastMessage(session.id).content).isEqualTo("半个答案")
        assertThat(manager.state.value).isEqualTo(SessionState.Idle)
        assertThat(manager.currentSessionId.value).isEqualTo(session.id)
    }

    @Test
    fun done_persists_answer_updates_title_and_returns_idle() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Content("## 答案：A\n解析内容"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        val session = store.sessions.values.single()
        val assistant = lastMessage(session.id)
        assertThat(assistant.status).isEqualTo("done")
        assertThat(assistant.content).isEqualTo("## 答案：A\n解析内容")
        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
        assertThat(manager.state.value).isEqualTo(SessionState.Idle)
        assertThat(manager.currentSessionId.value).isEqualTo(session.id)
    }

    @Test
    fun reasoning_is_streamed_and_persisted() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Reasoning("先分析"))
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Streaming
        assertThat(state.reasoning).isEqualTo("先分析")

        manager.stop()
        advanceUntilIdle()
        assertThat(lastMessage(store.sessions.values.single().id).reasoning).isEqualTo("先分析")
    }

    @Test
    fun failure_persists_error_and_emits_error_state() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Failure(AiErrorKind.NETWORK, "连接失败"))
        advanceUntilIdle()

        val session = store.sessions.values.single()
        assertThat(lastMessage(session.id).status).isEqualTo("error")

        val state = manager.state.value as SessionState.Error
        assertThat(state.sessionId).isEqualTo(session.id)
        assertThat(state.message).isEqualTo("连接失败")
        assertThat(state.kind).isEqualTo(AiErrorKind.NETWORK)
        assertThat(state.actions).containsExactly(RecoveryAction.RETRY)
        assertThat(aiClient.activeStreams).isEqualTo(0)
    }

    @Test
    fun auth_failure_surfaces_chinese_message_and_reenter_key_action() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Failure(AiErrorKind.AUTH, "HTTP 401"))
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.message).isEqualTo("API Key 无效或已过期，请重新填写")
        assertThat(state.actions).containsExactly(RecoveryAction.REENTER_KEY)
    }

    @Test
    fun network_failure_surfaces_chinese_message_and_retry_action() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Failure(AiErrorKind.NETWORK, "Failed to connect to /10.0.2.2"))
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.message).isEqualTo("网络连接失败，请检查网络后重试")
        assertThat(state.actions).containsExactly(RecoveryAction.RETRY)
    }

    @Test
    fun rate_limit_failure_offers_retry_and_switching_models() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Failure(AiErrorKind.RATE_LIMIT, "HTTP 429"))
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.message).isEqualTo("请求过于频繁或额度不足，请稍后重试或切换模型")
        assertThat(state.actions)
            .containsExactly(RecoveryAction.RETRY, RecoveryAction.SWITCH_MODEL)
    }

    @Test
    fun empty_done_is_reported_as_an_error_with_retry_and_switch_model() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.message).isEqualTo("模型未返回答案，请重试或切换模型")
        assertThat(state.actions)
            .containsExactly(RecoveryAction.RETRY, RecoveryAction.SWITCH_MODEL)
        assertThat(lastMessage(session.id).status).isEqualTo("error")
    }

    @Test
    fun empty_regenerate_answer_keeps_the_old_answer_and_reports_error() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("旧答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(manager.state.value).isInstanceOf(SessionState.Error::class.java)
        val row = lastMessage(sessionId)
        assertThat(row.content).isEqualTo("旧答案")
        assertThat(row.status).isEqualTo("done")
    }

    @Test
    fun exit_all_stops_stream_and_clears_current_session() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("部分"))
        advanceUntilIdle()

        manager.exitAll()
        advanceUntilIdle()

        assertThat(manager.currentSessionId.value).isNull()
        assertThat(manager.state.value).isEqualTo(SessionState.Idle)
        assertThat(manager.sendFollowUp("还在吗？")).isFalse()
        assertThat(lastMessage(store.sessions.values.single().id).status).isEqualTo("stopped")
    }

    @Test
    fun follow_up_streams_with_image_only_on_the_first_user_message() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("首答"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        imageStore.loadResult = bitmap()

        assertThat(manager.sendFollowUp("为什么？")).isTrue()
        advanceUntilIdle()

        val session = store.sessions.values.single()
        val messages = store.getMessages(session.id)
        assertThat(messages.map { it.role }).containsExactly("user", "assistant", "user", "assistant").inOrder()
        assertThat(messages[2].content).isEqualTo("为什么？")
        assertThat(messages.last().status).isEqualTo("streaming")
        assertThat(aiClient.streamCalls).isEqualTo(2)
        assertThat(aiClient.activeStreams).isEqualTo(1)

        val prompt = aiClient.lastMessages
        assertThat(prompt.count { it.imageBase64 != null }).isEqualTo(1)
        assertThat(prompt.first { it.imageBase64 != null }.content).isEqualTo("请解答截图中的题目")
        assertThat(prompt.first().content).contains(PromptBuilder.FOLLOW_UP_RULE)
        assertThat(prompt.last().role).isEqualTo("user")
        assertThat(prompt.last().content).isEqualTo("为什么？")
    }

    @Test
    fun missing_api_key_sets_auth_error_without_creating_a_session() = runTest {
        keyStore.key = null
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.kind).isEqualTo(AiErrorKind.AUTH)
        assertThat(state.sessionId).isEmpty()
        assertThat(store.sessions).isEmpty()
        assertThat(imageStore.savedIds).isEmpty()
        assertThat(aiClient.streamCalls).isEqualTo(0)
    }

    @Test
    fun missing_provider_sets_unknown_error_without_crashing() = runTest {
        settingsSource.settings.value = AppSettings(defaultProviderId = "missing-provider")
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.kind).isEqualTo(AiErrorKind.UNKNOWN)
        assertThat(aiClient.streamCalls).isEqualTo(0)
    }

    @Test
    fun streaming_content_is_persisted_only_after_the_debounce_window() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("第一段"))
        runCurrent()

        assertThat(lastMessage(session.id).content).isEmpty()

        advanceTimeBy(SessionManager.PERSIST_INTERVAL_MS - 1)
        assertThat(lastMessage(session.id).content).isEmpty()

        advanceTimeBy(1)
        runCurrent()

        assertThat(lastMessage(session.id).content).isEqualTo("第一段")
        assertThat(lastMessage(session.id).status).isEqualTo("streaming")
    }

    @Test
    fun title_is_truncated_to_eighty_characters() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Content("## " + "题".repeat(120) + "\n解析"))
        advanceUntilIdle()

        val title = store.sessions.values.single().title
        assertThat(title).isEqualTo("题".repeat(80))
    }

    @Test
    fun single_dollar_math_delimiters_are_stripped_from_the_title() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Content("解方程 \$x^2 - 5x + 6 = 0\$。\n解析"))
        advanceUntilIdle()

        assertThat(store.sessions.values.single().title)
            .isEqualTo("解方程 x^2 - 5x + 6 = 0。")
    }

    @Test
    fun double_dollar_math_delimiters_are_stripped_from_the_title() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Content("\$\$x+1\$\$\n解析"))
        advanceUntilIdle()

        assertThat(store.sessions.values.single().title).isEqualTo("x+1")
    }

    @Test
    fun title_stays_pending_until_the_first_line_is_complete() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("答案"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("解答中")

        aiClient.send(ChatStreamEvent.Content("：A\n解析"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
    }

    @Test
    fun done_without_newline_uses_the_full_answer_as_title() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("答案：A"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("解答中")

        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
    }

    @Test
    fun heading_only_first_line_gives_way_to_the_real_complete_line() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("##\n答案：A\n"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
    }

    @Test
    fun list_marker_only_first_line_gives_way_to_the_real_complete_line() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("-\n第一步\n"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("第一步")
    }

    @Test
    fun streaming_never_uses_an_incomplete_line_after_a_marker_only_line() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("##\n答案"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("解答中")
    }

    @Test
    fun termination_uses_the_final_line_after_a_marker_only_line() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("##\n答案：A"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("解答中")

        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
    }

    @Test
    fun marker_only_answer_at_termination_keeps_the_pending_title() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("##"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("解答中")
    }

    @Test
    fun bare_ordered_list_marker_is_skipped_for_the_real_complete_line() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("1.\n答案：A\n"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
    }

    @Test
    fun cjk_bare_ordered_marker_is_skipped_for_the_real_complete_line() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("1、\n答案：A\n"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
    }

    @Test
    fun bare_ordered_marker_alone_keeps_the_pending_title() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("1."))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("解答中")
    }

    @Test
    fun leading_blank_lines_resolve_to_the_first_real_line() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val session = store.sessions.values.single()

        aiClient.send(ChatStreamEvent.Content("\n\n答案：A\n"))
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
    }

    @Test
    fun follow_up_answer_does_not_change_the_session_title() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("答案：A\n解析内容"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val session = store.sessions.values.single()
        imageStore.loadResult = bitmap()

        assertThat(manager.sendFollowUp("为什么？")).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("因为这两条边是直角边。\n后续解释"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
    }

    @Test
    fun regenerate_of_a_follow_up_does_not_change_the_title() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("答案：A\n解析"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.sendFollowUp("为什么？")).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("因为勾股定理"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("换一种解释\n更多内容"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(store.getSession(sessionId)?.title).isEqualTo("答案：A")
    }

    @Test
    fun rapid_chunks_then_done_persist_full_content_as_done() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        repeat(40) { index ->
            aiClient.send(ChatStreamEvent.Reasoning("思考$index;"))
            aiClient.send(ChatStreamEvent.Content("答案$index;"))
        }
        aiClient.send(ChatStreamEvent.Content("结尾。"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        val session = store.sessions.values.single()
        val messages = store.getMessages(session.id)
        val assistant = messages.last()
        assertThat(assistant.status).isEqualTo("done")
        assertThat(assistant.content).isEqualTo(expectedAnswer(40, "结尾。"))
        assertThat(assistant.reasoning).isEqualTo(expectedReasoning(40))
        assertThat(messages.count { it.status == "streaming" }).isEqualTo(0)
        assertThat(manager.state.value).isEqualTo(SessionState.Idle)
    }

    @Test
    fun rapid_chunks_then_stop_persist_full_content_as_stopped() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        repeat(40) { index ->
            aiClient.send(ChatStreamEvent.Reasoning("思考$index;"))
            aiClient.send(ChatStreamEvent.Content("答案$index;"))
        }
        runCurrent()

        manager.stop()
        advanceUntilIdle()

        val session = store.sessions.values.single()
        val messages = store.getMessages(session.id)
        val assistant = messages.last()
        assertThat(assistant.status).isEqualTo("stopped")
        assertThat(assistant.content).isEqualTo(expectedAnswer(40))
        assertThat(assistant.reasoning).isEqualTo(expectedReasoning(40))
        assertThat(messages.count { it.status == "streaming" }).isEqualTo(0)
    }

    @Test
    fun screenshot_save_failure_publishes_error_without_creating_a_session() = runTest {
        imageStore.saveFailure = IllegalStateException("disk full")
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.sessionId).isEmpty()
        assertThat(state.message).isEqualTo("请求失败，请稍后重试")
        assertThat(state.kind).isEqualTo(AiErrorKind.UNKNOWN)
        assertThat(store.sessions).isEmpty()
        assertThat(aiClient.streamCalls).isEqualTo(0)
        assertThat(manager.currentSessionId.value).isNull()
    }

    @Test
    fun message_insert_failure_after_session_creation_publishes_error_without_streaming() = runTest {
        store.failOnMessageCall = 2
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val session = store.sessions.values.single()
        val state = manager.state.value as SessionState.Error
        assertThat(state.sessionId).isEqualTo(session.id)
        assertThat(state.message).isEqualTo("请求失败，请稍后重试")
        assertThat(state.kind).isEqualTo(AiErrorKind.UNKNOWN)
        // No assistant placeholder exists, so regenerate() would refuse: RETRY must not be offered
        // (T18 final review G3). This differs from a normal stream failure, which keeps RETRY.
        assertThat(state.actions).containsExactly(RecoveryAction.SWITCH_MODEL)
        assertThat(aiClient.streamCalls).isEqualTo(0)
        assertThat(store.getMessages(session.id).map { it.role }).containsExactly("user")
        assertThat(store.getMessages(session.id).none { it.status == "streaming" }).isTrue()
    }

    @Test
    fun follow_up_setup_failure_publishes_error_without_crashing() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("首答"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val session = store.sessions.values.single()
        imageStore.loadFailure = IllegalStateException("decode failed")

        assertThat(manager.sendFollowUp("为什么？")).isTrue()
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.sessionId).isEqualTo(session.id)
        assertThat(state.message).isEqualTo("请求失败，请稍后重试")
        // Setup failed before the assistant placeholder, so there is nothing to regenerate (G3).
        assertThat(state.actions).containsExactly(RecoveryAction.SWITCH_MODEL)
        assertThat(manager.currentSessionId.value).isEqualTo(session.id)
        assertThat(manager.sendFollowUp("再问一次")).isTrue()
        advanceUntilIdle()
        assertThat(store.getMessages(session.id).none { it.status == "streaming" }).isTrue()
        assertThat(aiClient.activeStreams).isEqualTo(0)
    }

    @Test
    fun custom_capture_never_uses_a_key_from_another_endpoint_or_the_legacy_slot() = runTest {
        settingsSource.settings.value = AppSettings(
            defaultProviderId = "custom",
            customBaseUrl = "https://other.example/v1",
            customModel = "vision",
        )
        keyStore.allowedIds = setOf("custom", "custom:https://original.example/v1")
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        assertThat(aiClient.streamCalls).isEqualTo(0)
        assertThat(imageStore.savedIds).isEmpty()
        assertThat((manager.state.value as SessionState.Error).kind).isEqualTo(AiErrorKind.AUTH)
    }

    @Test
    fun custom_provider_resolves_from_settings_and_uses_its_own_key() = runTest {
        settingsSource.settings.value = AppSettings(
            defaultProviderId = "custom",
            defaultModelId = "qwen4-max",
            customBaseUrl = "https://ws.example.com/compatible-mode/v1",
            customModel = "qwen4-max",
        )
        keyStore.key = "custom-key"
        keyStore.allowedIds = setOf("custom:https://ws.example.com/compatible-mode/v1")
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val session = store.sessions.values.single()
        assertThat(session.modelId).isEqualTo("qwen4-max")
        val config = aiClient.lastConfig!!
        assertThat(config.id).isEqualTo("custom")
        assertThat(config.baseUrl).isEqualTo("https://ws.example.com/compatible-mode/v1")
        assertThat(config.model).isEqualTo("qwen4-max")
        assertThat(aiClient.lastApiKey).isEqualTo("custom-key")
    }

    @Test
    fun custom_provider_normalizes_trailing_slash_in_the_base_url() = runTest {
        settingsSource.settings.value = AppSettings(
            defaultProviderId = "custom",
            customBaseUrl = "  https://ws.example.com/compatible-mode/v1/  ",
            customModel = "  qwen4-max  ",
        )
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val config = aiClient.lastConfig!!
        assertThat(config.baseUrl).isEqualTo("https://ws.example.com/compatible-mode/v1")
        assertThat(config.model).isEqualTo("qwen4-max")
    }

    @Test
    fun custom_provider_with_blank_base_url_sets_unknown_error_without_crashing() = runTest {
        settingsSource.settings.value = AppSettings(
            defaultProviderId = "custom",
            customBaseUrl = "",
            customModel = "qwen4-max",
        )
        keyStore.key = "custom-key"
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.kind).isEqualTo(AiErrorKind.UNKNOWN)
        assertThat(aiClient.streamCalls).isEqualTo(0)
        assertThat(store.sessions).isEmpty()
    }

    @Test
    fun custom_provider_with_blank_model_sets_unknown_error_without_crashing() = runTest {
        settingsSource.settings.value = AppSettings(
            defaultProviderId = "custom",
            customBaseUrl = "https://ws.example.com/compatible-mode/v1",
            customModel = "   ",
        )
        keyStore.key = "custom-key"
        val manager = newManager()

        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.kind).isEqualTo(AiErrorKind.UNKNOWN)
        assertThat(aiClient.streamCalls).isEqualTo(0)
        assertThat(store.sessions).isEmpty()
    }

    @Test
    fun open_session_sets_current_and_resets_state() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        manager.exitAll()

        assertThat(manager.openSession(sessionId)).isTrue()
        assertThat(manager.currentSessionId.value).isEqualTo(sessionId)
        assertThat(manager.state.value).isEqualTo(SessionState.Idle)
        assertThat(manager.openSession("missing-session")).isFalse()
        assertThat(manager.currentSessionId.value).isEqualTo(sessionId)
    }

    @Test
    fun follow_up_by_session_id_streams_for_that_history_session() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("首答"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        manager.exitAll()
        imageStore.loadResult = bitmap()

        assertThat(manager.sendFollowUp(sessionId, "从历史追问")).isTrue()
        advanceUntilIdle()

        assertThat(manager.currentSessionId.value).isEqualTo(sessionId)
        val messages = store.getMessages(sessionId)
        assertThat(messages.map { it.role })
            .containsExactly("user", "assistant", "user", "assistant").inOrder()
        assertThat(messages[2].content).isEqualTo("从历史追问")
        assertThat(messages.last().status).isEqualTo("streaming")
        assertThat(aiClient.streamCalls).isEqualTo(2)
        assertThat(aiClient.lastMessages.last().content).isEqualTo("从历史追问")
    }

    @Test
    fun regenerate_keeps_the_old_answer_until_the_new_one_arrives() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("旧答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()

        // The replacement is commit-on-content: no event has arrived yet, so the previous answer
        // must still be intact in the database (C1).
        val started = store.getMessages(sessionId)
        assertThat(started.map { it.role }).containsExactly("user", "assistant").inOrder()
        assertThat(started.last().status).isEqualTo("done")
        assertThat(started.last().content).isEqualTo("旧答案")
        assertThat(aiClient.lastMessages.none { it.content == "旧答案" }).isTrue()

        aiClient.send(ChatStreamEvent.Content("新答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        val finished = store.getMessages(sessionId)
        assertThat(finished).hasSize(2)
        assertThat(finished.last().content).isEqualTo("新答案")
        assertThat(finished.last().status).isEqualTo("done")
        assertThat(aiClient.streamCalls).isEqualTo(2)
    }

    @Test
    fun regenerate_failure_before_the_first_chunk_keeps_the_old_answer() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("旧答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Failure(AiErrorKind.AUTH, "HTTP 401"))
        advanceUntilIdle()

        assertThat(manager.state.value).isInstanceOf(SessionState.Error::class.java)
        val row = lastMessage(sessionId)
        assertThat(row.content).isEqualTo("旧答案")
        assertThat(row.status).isEqualTo("done")
    }

    @Test
    fun regenerate_stopped_before_the_first_chunk_keeps_the_old_answer() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("旧答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()
        manager.stop()
        advanceUntilIdle()

        val row = lastMessage(sessionId)
        assertThat(row.content).isEqualTo("旧答案")
        assertThat(row.status).isEqualTo("done")
    }

    @Test
    fun regenerate_whitespace_only_chunk_then_failure_keeps_the_old_answer() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("旧答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("\n\n"))
        aiClient.send(ChatStreamEvent.Failure(AiErrorKind.NETWORK, "断开"))
        advanceUntilIdle()

        assertThat(manager.state.value).isInstanceOf(SessionState.Error::class.java)
        val row = lastMessage(sessionId)
        assertThat(row.content).isEqualTo("旧答案")
        assertThat(row.status).isEqualTo("done")
    }

    @Test
    fun regenerate_whitespace_only_chunk_then_empty_done_keeps_the_old_answer() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("旧答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("\n"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(manager.state.value).isInstanceOf(SessionState.Error::class.java)
        val row = lastMessage(sessionId)
        assertThat(row.content).isEqualTo("旧答案")
        assertThat(row.status).isEqualTo("done")
    }

    @Test
    fun regenerate_reasoning_only_then_failure_keeps_the_old_answer() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("旧答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Reasoning("再想想"))
        aiClient.send(ChatStreamEvent.Failure(AiErrorKind.NETWORK, "断开"))
        advanceUntilIdle()

        assertThat(manager.state.value).isInstanceOf(SessionState.Error::class.java)
        val row = lastMessage(sessionId)
        assertThat(row.content).isEqualTo("旧答案")
        assertThat(row.status).isEqualTo("done")
    }

    @Test
    fun regenerate_partial_then_failure_commits_the_partial_replacement() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("旧答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("新"))
        aiClient.send(ChatStreamEvent.Failure(AiErrorKind.NETWORK, "断开"))
        advanceUntilIdle()

        val row = lastMessage(sessionId)
        assertThat(row.content).isEqualTo("新")
        assertThat(row.status).isEqualTo("error")
    }

    @Test
    fun regenerate_updates_title_from_the_new_answer() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("## 旧标题"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("## 新标题"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        assertThat(store.getSession(sessionId)?.title).isEqualTo("新标题")
    }

    @Test
    fun the_title_is_the_recognized_question_not_the_answer() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        // The card title is read from the question header as soon as its line completes, so the
        // header arrives in its own chunk and the answer follows.
        aiClient.send(ChatStreamEvent.Content("【题目】解方程 x² − 5x + 6 = 0\n"))
        aiClient.send(ChatStreamEvent.Content("答案：x₁ = 2，x₂ = 3"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        val session = store.sessions.values.single()
        assertThat(store.getSession(session.id)?.title).isEqualTo("解方程 x² − 5x + 6 = 0")
        assertThat(store.getSession(session.id)?.question).isEqualTo("解方程 x² − 5x + 6 = 0")
        // The marker is a title device, not part of the answer the user reads.
        assertThat(lastMessage(session.id).content).isEqualTo("答案：x₁ = 2，x₂ = 3")
    }

    @Test
    fun the_whole_recognized_question_is_kept_for_the_detail_card() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        // The question is the detail page's card content, not just a history title: a long
        // sentence must survive intact so the card can show all of it.
        val question = "求等比级数 \$\\sum_{k=0}^{\\infty}\\left(e^{-\\pi}\\right)^{k}\$ 的和" +
            "（即 \$\\lim_{N\\to\\infty}\\sum_{k=0}^{N}(e^{-\\pi})^k\$），并讨论 \$k\$ 从 \$1\$ 开始" +
            "时的收敛性与部分和的变化趋势，并说明该级数的和与首项、公比之间的关系。" +
            "最后给出该级数前 \$N\$ 项和的表达式以及当 \$N\\to\\infty\$ 时的极限值。"
        assertThat(question.length).isGreaterThan(120)

        aiClient.send(ChatStreamEvent.Content("【题目】$question\n"))
        aiClient.send(ChatStreamEvent.Content("答案：…"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        val session = store.sessions.values.single()
        assertThat(store.getSession(session.id)?.question).isEqualTo(question)
    }

    @Test
    fun a_streaming_answer_hides_the_question_header_from_the_body() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Content("【题目】求 ∫ x·e^(2x) dx\n第一行"))
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Streaming
        assertThat(state.answer).isEqualTo("第一行")
    }

    @Test
    fun an_answer_without_the_header_keeps_the_first_answer_line_as_the_title() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        aiClient.send(ChatStreamEvent.Content("答案：A\n解析内容"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()

        val session = store.sessions.values.single()
        assertThat(store.getSession(session.id)?.title).isEqualTo("答案：A")
        assertThat(store.getSession(session.id)?.question).isEmpty()
    }

    @Test
    fun follow_up_by_id_and_regenerate_are_rejected_while_streaming() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id

        assertThat(manager.sendFollowUp(sessionId, "现在能问吗")).isFalse()
        assertThat(manager.regenerate(sessionId)).isFalse()
        assertThat(aiClient.streamCalls).isEqualTo(1)
    }

    @Test
    fun regenerate_returns_false_without_a_trailing_assistant_message() = runTest {
        val manager = newManager()
        val session = store.createSession("history/x.webp", "screen", "model", "标题")
        store.addMessage(session.id, "user", "问题", null, null, "done")

        assertThat(manager.regenerate(session.id)).isFalse()
        assertThat(manager.regenerate("missing-session")).isFalse()
        assertThat(store.getMessages(session.id).map { it.role }).containsExactly("user")
    }

    @Test
    fun regenerate_without_key_surfaces_error_and_keeps_the_old_answer() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()
        aiClient.send(ChatStreamEvent.Content("旧答案"))
        aiClient.send(ChatStreamEvent.Done)
        advanceUntilIdle()
        val sessionId = store.sessions.values.single().id
        imageStore.loadResult = bitmap()
        keyStore.key = null

        assertThat(manager.regenerate(sessionId)).isTrue()
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Error
        assertThat(state.sessionId).isEqualTo(sessionId)
        assertThat(state.kind).isEqualTo(AiErrorKind.AUTH)
        assertThat(lastMessage(sessionId).content).isEqualTo("旧答案")
    }

    @Test
    fun context_compression_is_published_and_preserved_across_chunks() = runTest {
        val manager = newManager()
        val session = store.createSession("history/x.webp", "screen", "model", "标题")
        store.addMessage(session.id, "user", "请解答截图中的题目", null, null, "done")
        repeat(12) { i ->
            store.addMessage(session.id, "assistant", "答案 $i", null, "model", "done")
            store.addMessage(session.id, "user", "追问 $i", null, null, "done")
        }
        imageStore.loadResult = bitmap()

        assertThat(manager.sendFollowUp(session.id, "再问一次")).isTrue()
        advanceUntilIdle()

        val started = manager.state.value as SessionState.Streaming
        assertThat(started.contextCompressed).isTrue()

        aiClient.send(ChatStreamEvent.Content("部分"))
        advanceUntilIdle()
        val firstChunk = manager.state.value as SessionState.Streaming
        assertThat(firstChunk.contextCompressed).isTrue()
        assertThat(firstChunk.answer).isEqualTo("部分")

        aiClient.send(ChatStreamEvent.Content("答案"))
        advanceUntilIdle()
        val secondChunk = manager.state.value as SessionState.Streaming
        assertThat(secondChunk.contextCompressed).isTrue()
        assertThat(secondChunk.answer).isEqualTo("部分答案")
    }

    @Test
    fun a_short_conversation_streams_without_the_compression_flag() = runTest {
        val manager = newManager()
        manager.startCapture(bitmap(), "screen")
        advanceUntilIdle()

        val state = manager.state.value as SessionState.Streaming
        assertThat(state.contextCompressed).isFalse()
    }

    private fun expectedAnswer(chunks: Int, suffix: String = ""): String = buildString {
        repeat(chunks) { append("答案$it;") }
        append(suffix)
    }

    private fun expectedReasoning(chunks: Int): String = buildString {
        repeat(chunks) { append("思考$it;") }
    }

    private class FakeSessionStore : SessionStore {
        val sessions = LinkedHashMap<String, SessionEntity>()
        private val messages = mutableListOf<MessageEntity>()
        private var counter = 0
        private var messageCalls = 0
        var failOnMessageCall: Int? = null
        var beforeStopped: suspend () -> Unit = {}
        var beforeClear: suspend () -> Unit = {}

        override fun observeSessions(): Flow<List<SessionEntity>> = flowOf(sessions.values.toList())

        override fun search(q: String): Flow<List<SessionEntity>> = flowOf(emptyList())

        override fun observeMessages(sessionId: String): Flow<List<MessageEntity>> = flowOf(messagesFor(sessionId))

        override suspend fun getSession(id: String): SessionEntity? = sessions[id]

        override suspend fun getMessages(id: String): List<MessageEntity> = messagesFor(id)

        private fun messagesFor(id: String) = messages.filter { it.sessionId == id }

        override suspend fun createSession(
            imagePath: String,
            source: String,
            modelId: String,
            title: String,
        ): SessionEntity {
            val id = "session-${++counter}"
            val entity = SessionEntity(
                id = id,
                createdAt = counter.toLong(),
                updatedAt = counter.toLong(),
                source = source,
                imagePath = imagePath,
                title = title,
                modelId = modelId,
            )
            sessions[id] = entity
            return entity
        }

        override suspend fun addMessage(
            sessionId: String,
            role: String,
            content: String,
            reasoning: String?,
            modelId: String?,
            status: String,
        ): MessageEntity {
            messageCalls++
            if (messageCalls == failOnMessageCall) throw IllegalStateException("message insert failed")
            val entity = MessageEntity(
                id = "message-${++counter}",
                sessionId = sessionId,
                role = role,
                content = content,
                reasoning = reasoning,
                modelId = modelId,
                status = status,
                createdAt = counter.toLong(),
            )
            messages += entity
            return entity
        }

        override suspend fun updateMessage(id: String, content: String, reasoning: String?, status: String) {
            if (status == "stopped") beforeStopped()
            val index = messages.indexOfFirst { it.id == id }
            if (index >= 0) {
                messages[index] = messages[index].copy(content = content, reasoning = reasoning, status = status)
            }
        }

        override suspend fun updateSessionTitle(id: String, title: String) {
            sessions[id]?.let { sessions[id] = it.copy(title = title) }
        }

        override suspend fun updateSessionQuestion(id: String, question: String) {
            sessions[id]?.let { sessions[id] = it.copy(question = question) }
        }

        var reconcileCalls = 0
        var reconcileFailures = 0

        override suspend fun markStreamingMessagesStopped(): Int {
            reconcileCalls++
            if (reconcileFailures > 0) {
                reconcileFailures--
                throw IllegalStateException("sweep failed")
            }
            var changed = 0
            for (index in messages.indices) {
                if (messages[index].status == "streaming") {
                    messages[index] = messages[index].copy(status = "stopped")
                    changed++
                }
            }
            return changed
        }

        override suspend fun deleteSession(id: String) {
            sessions.remove(id)
            messages.removeAll { it.sessionId == id }
        }

        override suspend fun clearAll() {
            beforeClear()
            sessions.clear()
            messages.clear()
        }
    }

    private class FakeImageStore : ImageStore {
        val savedIds = mutableListOf<String>()
        var loadResult: Bitmap? = null
        var saveFailure: Exception? = null
        var loadFailure: Exception? = null

        override suspend fun saveScreenshot(bitmap: Bitmap, id: String): String {
            saveFailure?.let { throw it }
            savedIds += id
            return "history/$id.webp"
        }

        override suspend fun load(path: String): Bitmap? {
            loadFailure?.let { throw it }
            return loadResult
        }

        override suspend fun delete(path: String) = Unit

        override suspend fun deleteAll() = Unit

        override suspend fun totalBytes(): Long = 0L
    }

    private class FakeApiKeyStore(var key: String?) : ApiKeyStore {
        var allowedIds: Set<String>? = null
        override fun getKey(providerId: String): String? = key.takeIf { allowedIds?.contains(providerId) != false }

        override fun putKey(providerId: String, key: String) {
            this.key = key
        }

        override fun removeKey(providerId: String) {
            key = null
        }

        override fun clear() {
            key = null
        }
    }

    private class FakeSettingsSource : SettingsSource {
        override val settings = MutableStateFlow(AppSettings())
    }

    private class FakeImageEncoder : ImageEncoder {
        var calls = 0

        override fun toBase64Jpeg(bitmap: Bitmap, maxLongSide: Int): String {
            calls++
            return "encoded-image"
        }
    }

    private class FakeAiClient : AiClient {
        private val events = MutableSharedFlow<ChatStreamEvent>(extraBufferCapacity = 1024)
        var activeStreams = 0
            private set
        var streamCalls = 0
            private set
        var lastMessages: List<ChatMessage> = emptyList()
            private set
        var lastConfig: ProviderConfig? = null
            private set
        var lastApiKey: String? = null
            private set

        override fun stream(
            config: ProviderConfig,
            apiKey: String,
            messages: List<ChatMessage>,
            quickMode: Boolean,
        ): Flow<ChatStreamEvent> = flow {
            streamCalls++
            lastConfig = config
            lastApiKey = apiKey
            lastMessages = messages
            activeStreams++
            try {
                events.collect { emit(it) }
            } finally {
                activeStreams--
            }
        }

        suspend fun send(event: ChatStreamEvent) {
            events.emit(event)
        }
    }
}
