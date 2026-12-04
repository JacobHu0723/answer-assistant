package com.jacob.answerassistant.ui.history

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.ai.AiErrorKind
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.data.repository.SessionStore
import com.jacob.answerassistant.overlay.OverlayController
import com.jacob.answerassistant.session.SessionManager
import com.jacob.answerassistant.session.SessionState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Behavior of the session detail screen: the session and message flows, follow-up/stop/regenerate
 * delegation to the single-owner [SessionManager], and the inline error state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    class MainDispatcherRule(
        val testDispatcher: TestDispatcher = UnconfinedTestDispatcher(),
    ) : TestWatcher() {
        override fun starting(description: Description) {
            Dispatchers.setMain(testDispatcher)
        }

        override fun finished(description: Description) {
            Dispatchers.resetMain()
        }
    }

    private val store = FakeSessionStore()
    private val overlay = mockk<OverlayController>(relaxed = true)
    private val managerState = MutableStateFlow<SessionState>(SessionState.Idle)
    private val manager = mockk<SessionManager>(relaxed = true) {
        every { state } returns managerState
        coEvery { sendFollowUp(any(), any()) } returns true
        coEvery { regenerate(any()) } returns true
    }

    private fun newViewModel(): SessionDetailViewModel = SessionDetailViewModel(
        sessionStore = store,
        sessionManager = manager,
        overlayController = overlay,
        savedStateHandle = SavedStateHandle(mapOf(SessionDetailViewModel.ARG_SESSION_ID to "s1")),
    )

    private fun TestScope.collectState(vm: SessionDetailViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.session.collect { }
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.messages.collect { }
        }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.isLoaded.collect { }
        }
    }

    @Test
    fun exposes_session_and_messages_from_the_store() =
        runTest(mainDispatcherRule.testDispatcher) {
            store.sessionsFlow.value = listOf(session("s1", "答案：A"), session("s2", "另一题"))
            store.setMessages(
                listOf(
                    message("m1", "s1", "user", "请解答截图中的题目"),
                    message("m2", "s1", "assistant", "答案：A"),
                ),
            )
            val vm = newViewModel()
            collectState(vm)
            runCurrent()

            assertThat(vm.session.value?.id).isEqualTo("s1")
            assertThat(vm.messages.value.map { it.id }).containsExactly("m1", "m2")
        }

    @Test
    fun opening_a_detail_does_not_repoint_the_manager_session() =
        runTest(mainDispatcherRule.testDispatcher) {
            store.sessionsFlow.value = listOf(session("s1", "答案：A"), session("s2", "另一题"))
            newViewModel()
            runCurrent()

            // Browsing history must not hijack the overlay's current session (R45).
            coVerify(exactly = 0) { manager.openSession(any()) }
        }

    @Test
    fun is_loaded_stays_false_until_the_store_emits() = runTest(mainDispatcherRule.testDispatcher) {
        store.sessionsFlow.value = listOf(session("s1", "答案：A"))
        val vm = newViewModel()
        assertThat(vm.isLoaded.value).isFalse()

        collectState(vm)
        runCurrent()

        assertThat(vm.isLoaded.value).isTrue()
    }

    @Test
    fun send_follow_up_targets_the_open_session() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.sendFollowUp("  为什么第二步成立？ ")
        runCurrent()

        coVerify { manager.sendFollowUp("s1", "为什么第二步成立？") }
        // The no-arg overload targets the manager's current session and must never be used here.
        verify(exactly = 0) { manager.sendFollowUp(any<String>()) }
    }

    @Test
    fun blank_follow_up_is_ignored() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.sendFollowUp("   ")
        runCurrent()

        coVerify(exactly = 0) { manager.sendFollowUp(any(), any()) }
    }

    @Test
    fun regenerate_targets_the_open_session() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.regenerate()
        runCurrent()

        coVerify { manager.regenerate("s1") }
    }

    @Test
    fun rejected_follow_up_sets_the_busy_flag() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { manager.sendFollowUp(any(), any()) } returns false
        val vm = newViewModel()

        vm.sendFollowUp("继续")
        runCurrent()

        assertThat(vm.actionRejected.value).isTrue()
    }

    @Test
    fun accepted_follow_up_clears_the_busy_flag() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        coEvery { manager.sendFollowUp(any(), any()) } returns false
        vm.sendFollowUp("继续")
        runCurrent()
        assertThat(vm.actionRejected.value).isTrue()

        coEvery { manager.sendFollowUp(any(), any()) } returns true
        vm.sendFollowUp("再试一次")
        runCurrent()

        assertThat(vm.actionRejected.value).isFalse()
    }

    @Test
    fun busy_rejection_clears_when_the_other_stream_stops() =
        runTest(mainDispatcherRule.testDispatcher) {
            coEvery { manager.sendFollowUp(any(), any()) } returns false
            managerState.value = SessionState.Streaming("other", "答案", "")
            val vm = newViewModel()

            vm.sendFollowUp("继续")
            runCurrent()
            assertThat(vm.actionRejected.value).isTrue()

            managerState.value = SessionState.Idle
            runCurrent()

            assertThat(vm.actionRejected.value).isFalse()
        }

    @Test
    fun failed_regenerate_sets_the_busy_flag() = runTest(mainDispatcherRule.testDispatcher) {
        coEvery { manager.regenerate(any()) } returns false
        val vm = newViewModel()

        vm.regenerate()
        runCurrent()

        assertThat(vm.actionRejected.value).isTrue()
    }

    @Test
    fun successful_regenerate_clears_the_busy_flag() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        coEvery { manager.regenerate(any()) } returns false
        vm.regenerate()
        runCurrent()
        assertThat(vm.actionRejected.value).isTrue()

        coEvery { manager.regenerate(any()) } returns true
        vm.regenerate()
        runCurrent()

        assertThat(vm.actionRejected.value).isFalse()
    }

    @Test
    fun stop_delegates_to_the_manager() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.stop()

        verify { manager.stop() }
    }

    @Test
    fun streaming_and_error_state_are_exposed_for_the_screen() =
        runTest(mainDispatcherRule.testDispatcher) {
            val vm = newViewModel()

            managerState.value = SessionState.Streaming("s1", "部分答案", "部分思考")
            assertThat(vm.state.value).isEqualTo(SessionState.Streaming("s1", "部分答案", "部分思考"))

            val error = SessionState.Error("s1", "未配置 API Key，请先在设置中添加", AiErrorKind.AUTH)
            managerState.value = error
            assertThat(vm.state.value).isEqualTo(error)
        }

    @Test
    fun deleting_a_streaming_session_stops_dismisses_and_deletes() =
        runTest(mainDispatcherRule.testDispatcher) {
            store.sessionsFlow.value = listOf(session("s1", "答案：A"))
            managerState.value = SessionState.Streaming("s1", "部分答案", "")
            val vm = newViewModel()

            vm.delete()
            runCurrent()

            verify { manager.stop() }
            verify { overlay.dismissPanel() }
            assertThat(store.deleted).containsExactly("s1")
            assertThat(vm.deleted.value).isTrue()
        }

    @Test
    fun deleting_a_non_streaming_session_only_deletes() =
        runTest(mainDispatcherRule.testDispatcher) {
            store.sessionsFlow.value = listOf(session("s1", "答案：A"))
            val vm = newViewModel()

            vm.delete()
            runCurrent()

            verify(exactly = 0) { manager.stop() }
            verify(exactly = 0) { overlay.dismissPanel() }
            assertThat(store.deleted).containsExactly("s1")
            assertThat(vm.deleted.value).isTrue()
        }

    @Test
    fun deleting_a_disappeared_session_still_emits_deleted() =
        runTest(mainDispatcherRule.testDispatcher) {
            // Another screen (or a clear-all) already removed it; the detail must still pop back.
            val vm = newViewModel()

            vm.delete()
            runCurrent()

            assertThat(vm.deleted.value).isTrue()
        }

    @Test
    fun deleting_this_session_leaves_another_sessions_stream_alone() =
        runTest(mainDispatcherRule.testDispatcher) {
            managerState.value = SessionState.Streaming("s2", "另一题", "")
            val vm = newViewModel()

            vm.delete()
            runCurrent()

            verify(exactly = 0) { manager.stop() }
            verify(exactly = 0) { overlay.dismissPanel() }
            assertThat(store.deleted).containsExactly("s1")
        }

    private fun session(id: String, title: String) = SessionEntity(
        id = id,
        createdAt = 0L,
        updatedAt = 0L,
        source = "screen",
        imagePath = "history/$id.webp",
        title = title,
        modelId = "model",
    )

    private fun message(id: String, sessionId: String, role: String, content: String) = MessageEntity(
        id = id,
        sessionId = sessionId,
        role = role,
        content = content,
        reasoning = null,
        modelId = null,
        status = "done",
        createdAt = 0L,
    )

    private class FakeSessionStore : SessionStore {
        val sessionsFlow = MutableStateFlow<List<SessionEntity>>(emptyList())
        val deleted = mutableListOf<String>()
        private val messagesFlow = MutableStateFlow<List<MessageEntity>>(emptyList())

        fun setMessages(messages: List<MessageEntity>) {
            messagesFlow.value = messages
        }

        override fun observeSessions(): Flow<List<SessionEntity>> = sessionsFlow

        override fun search(q: String): Flow<List<SessionEntity>> = sessionsFlow

        override fun observeMessages(sessionId: String): Flow<List<MessageEntity>> =
            messagesFlow.map { messages -> messages.filter { it.sessionId == sessionId } }

        override suspend fun getSession(id: String): SessionEntity? =
            sessionsFlow.value.firstOrNull { it.id == id }

        override suspend fun getMessages(id: String): List<MessageEntity> =
            messagesFlow.value.filter { it.sessionId == id }

        override suspend fun createSession(
            imagePath: String,
            source: String,
            modelId: String,
            title: String,
        ): SessionEntity = error("not used")

        override suspend fun addMessage(
            sessionId: String,
            role: String,
            content: String,
            reasoning: String?,
            modelId: String?,
            status: String,
        ): MessageEntity = error("not used")

        override suspend fun updateMessage(
            id: String,
            content: String,
            reasoning: String?,
            status: String,
        ) = Unit

        override suspend fun updateSessionTitle(id: String, title: String) = Unit

        override suspend fun updateSessionQuestion(id: String, question: String) = Unit

        override suspend fun markStreamingMessagesStopped(): Int = 0

        override suspend fun deleteSession(id: String) {
            deleted += id
        }

        override suspend fun clearAll() = Unit
    }
}
