package com.jacob.answerassistant.ui.history

import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.data.image.ImageStore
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
import kotlinx.coroutines.test.advanceTimeBy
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
 * Behavior of the history tab: the store list, the debounced search (title and answer text),
 * and single-session deletion.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HistoryViewModelTest {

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
    private val sessionManager = mockk<SessionManager>(relaxed = true)
    private val overlay = mockk<OverlayController>(relaxed = true)
    private val imageStore = mockk<ImageStore>(relaxed = true)
    private val sessionState = MutableStateFlow<SessionState>(SessionState.Idle)

    init {
        every { sessionManager.state } returns sessionState
    }

    private fun historyViewModel() = HistoryViewModel(
        store,
        sessionManager,
        overlay,
        imageStore,
        mainDispatcherRule.testDispatcher,
    )

    private fun TestScope.collectSessions(vm: HistoryViewModel) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.sessions.collect { }
        }
    }

    @Test
    fun sessions_follow_store_and_blank_query_shows_everything() =
        runTest(mainDispatcherRule.testDispatcher) {
            store.sessionsFlow.value = listOf(session("s1", "答案：A"), session("s2", "另一题"))
            val vm = historyViewModel()
            collectSessions(vm)
            runCurrent()

            assertThat(vm.sessions.value.map { it.id }).containsExactly("s1", "s2")

            vm.search("勾股")
            advanceTimeBy(HistoryViewModel.SEARCH_DEBOUNCE_MS + 1)
            runCurrent()
            vm.search("")
            advanceTimeBy(HistoryViewModel.SEARCH_DEBOUNCE_MS + 1)
            runCurrent()

            assertThat(vm.sessions.value.map { it.id }).containsExactly("s1", "s2")
        }

    @Test
    fun search_debounces_then_filters_by_answer_text() =
        runTest(mainDispatcherRule.testDispatcher) {
            store.sessionsFlow.value = listOf(session("s1", "答案：A"), session("s2", "另一题"))
            store.setMessages(
                listOf(
                    message("m1", "s1", "assistant", "根据勾股定理，斜边为 5"),
                    message("m2", "s2", "assistant", "与直角三角形无关"),
                ),
            )
            val vm = historyViewModel()
            collectSessions(vm)
            runCurrent()

            vm.search("勾股")
            advanceTimeBy(HistoryViewModel.SEARCH_DEBOUNCE_MS - 1)
            runCurrent()
            assertThat(store.searchCalls).isEmpty()

            advanceTimeBy(1)
            runCurrent()

            assertThat(store.searchCalls).containsExactly("勾股")
            assertThat(vm.sessions.value.map { it.id }).containsExactly("s1")
        }

    @Test
    fun search_matches_the_title_too() = runTest(mainDispatcherRule.testDispatcher) {
        store.sessionsFlow.value = listOf(session("s1", "勾股定理应用"), session("s2", "另一题"))
        val vm = historyViewModel()
        collectSessions(vm)
        runCurrent()

        vm.search("勾股")
        advanceTimeBy(HistoryViewModel.SEARCH_DEBOUNCE_MS + 1)
        runCurrent()

        assertThat(vm.sessions.value.map { it.id }).containsExactly("s1")
    }

    @Test
    fun query_is_hoisted_and_follows_search() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = historyViewModel()

        assertThat(vm.query.value).isEmpty()
        vm.search("勾股")
        assertThat(vm.query.value).isEqualTo("勾股")
        vm.search("")
        assertThat(vm.query.value).isEmpty()
    }

    @Test
    fun delete_removes_the_session_from_the_store() = runTest(mainDispatcherRule.testDispatcher) {
        store.sessionsFlow.value = listOf(session("s1", "答案：A"))
        val vm = historyViewModel()
        collectSessions(vm)
        runCurrent()

        vm.delete("s1")
        runCurrent()

        assertThat(store.deleted).containsExactly("s1")
        assertThat(vm.sessions.value).isEmpty()
    }

    @Test
    fun delete_does_not_clear_other_sessions() = runTest(mainDispatcherRule.testDispatcher) {
        store.sessionsFlow.value = listOf(session("s1", "答案：A"), session("s2", "另一题"))
        val vm = historyViewModel()
        collectSessions(vm)
        runCurrent()

        vm.delete("s1")
        runCurrent()

        assertThat(vm.sessions.value.map { it.id }).containsExactly("s2")
    }

    @Test
    fun clearing_history_uses_the_manager_and_reports_failure_for_retry() =
        runTest(mainDispatcherRule.testDispatcher) {
            val vm = historyViewModel()
            coEvery { sessionManager.clearHistory() } throws IllegalStateException("clear failed")
            vm.clearAll()
            runCurrent()
            assertThat(vm.clearFailed.value).isTrue()
            assertThat(vm.isClearing.value).isFalse()
            coEvery { sessionManager.clearHistory() } returns Unit
            vm.clearAll()
            runCurrent()
            assertThat(vm.clearFailed.value).isFalse()
            coVerify(exactly = 2) { sessionManager.clearHistory() }
            verify { overlay.dismissPanel() }
        }

    @Test
    fun deleting_the_streaming_session_stops_it_and_dismisses_the_panel() =
        runTest(mainDispatcherRule.testDispatcher) {
            store.sessionsFlow.value = listOf(session("s1", "答案：A"))
            sessionState.value = SessionState.Streaming("s1", "正在", "")
            val vm = historyViewModel()
            collectSessions(vm)
            runCurrent()

            vm.delete("s1")
            runCurrent()

            verify { sessionManager.stop() }
            verify { overlay.dismissPanel() }
            assertThat(store.deleted).containsExactly("s1")
        }

    @Test
    fun deleting_another_session_leaves_the_stream_alone() =
        runTest(mainDispatcherRule.testDispatcher) {
            store.sessionsFlow.value = listOf(session("s1", "答案：A"), session("s2", "另一题"))
            sessionState.value = SessionState.Streaming("s2", "正在", "")
            val vm = historyViewModel()
            collectSessions(vm)
            runCurrent()

            vm.delete("s1")
            runCurrent()

            verify(exactly = 0) { sessionManager.stop() }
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

    /** In-memory store that applies the real LIKE-style semantics in memory. */
    private class FakeSessionStore : SessionStore {
        val sessionsFlow = MutableStateFlow<List<SessionEntity>>(emptyList())
        private val messagesFlow = MutableStateFlow<List<MessageEntity>>(emptyList())
        val searchCalls = mutableListOf<String>()
        val deleted = mutableListOf<String>()

        fun setMessages(messages: List<MessageEntity>) {
            messagesFlow.value = messages
        }

        override fun observeSessions(): Flow<List<SessionEntity>> = sessionsFlow

        override fun search(q: String): Flow<List<SessionEntity>> {
            searchCalls += q
            return sessionsFlow.map { sessions ->
                sessions.filter { session ->
                    session.title.contains(q) ||
                        messagesFlow.value.any { it.sessionId == session.id && it.content.contains(q) }
                }
            }
        }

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
            sessionsFlow.value = sessionsFlow.value.filterNot { it.id == id }
            messagesFlow.value = messagesFlow.value.filterNot { it.sessionId == id }
        }

        override suspend fun clearAll() {
            sessionsFlow.value = emptyList()
            messagesFlow.value = emptyList()
        }
    }
}
