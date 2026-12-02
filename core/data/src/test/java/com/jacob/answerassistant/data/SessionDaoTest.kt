package com.jacob.answerassistant.data

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.db.AnswerDatabase
import com.jacob.answerassistant.data.image.FileImageStore
import com.jacob.answerassistant.data.repository.SessionRepository
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SessionDaoTest {

    private lateinit var context: Context
    private lateinit var db: AnswerDatabase
    private lateinit var repo: SessionRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AnswerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = SessionRepository(db.sessionDao(), db.messageDao(), FileImageStore(context))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun createSession_generatesIdAndTimestamps() = runBlocking<Unit> {
        val before = System.currentTimeMillis()
        val session = repo.createSession("/tmp/a.webp", "screen", "deepseek", "答案：B")
        val after = System.currentTimeMillis()

        assertThat(session.id).isNotEmpty()
        assertThat(session.createdAt).isAtLeast(before)
        assertThat(session.createdAt).isAtMost(after)
        assertThat(session.updatedAt).isEqualTo(session.createdAt)
        assertThat(repo.getSession(session.id)).isEqualTo(session)
    }

    @Test
    fun markStreamingMessagesStopped_changes_only_streaming_rows() = runBlocking<Unit> {
        val session = repo.createSession("/tmp/a.webp", "screen", "deepseek", "答案：B")
        repo.addMessage(session.id, "user", "题目", null, null, "done")
        repo.addMessage(session.id, "assistant", "中断前的部分", null, "deepseek", "streaming")

        assertThat(repo.markStreamingMessagesStopped()).isEqualTo(1)

        val byContent = repo.getMessages(session.id).associateBy { it.content }
        assertThat(byContent.getValue("中断前的部分").status).isEqualTo("stopped")
        assertThat(byContent.getValue("题目").status).isEqualTo("done")
    }

    @Test
    fun search_matches_message_content() = runBlocking<Unit> {
        val session = repo.createSession("/tmp/a.webp", "screen", "deepseek", "答案：B")
        repo.addMessage(session.id, "assistant", "第二步用勾股定理", null, "deepseek", "done")

        assertThat(repo.search("勾股").first()).hasSize(1)
        assertThat(repo.search("答案").first()).hasSize(1)
    }

    @Test
    fun search_ignores_sessions_without_match() = runBlocking<Unit> {
        val matching = repo.createSession("/tmp/a.webp", "screen", "deepseek", "勾股定理")
        repo.createSession("/tmp/b.webp", "screen", "deepseek", "无关标题")

        val results = repo.search("勾股").first()

        assertThat(results.map { it.id }).containsExactly(matching.id)
    }

    @Test
    fun search_treats_percent_as_a_literal_character() = runBlocking<Unit> {
        val literal = repo.createSession("/tmp/a.webp", "screen", "deepseek", "满分 100%")
        repo.createSession("/tmp/b.webp", "screen", "deepseek", "满分 1000")

        val results = repo.search("100%").first()

        assertThat(results.map { it.id }).containsExactly(literal.id)
    }

    @Test
    fun search_treats_underscore_as_a_literal_character() = runBlocking<Unit> {
        val literal = repo.createSession("/tmp/a.webp", "screen", "deepseek", "a_b")
        repo.createSession("/tmp/b.webp", "screen", "deepseek", "axb")

        val results = repo.search("a_b").first()

        assertThat(results.map { it.id }).containsExactly(literal.id)
    }

    @Test
    fun search_escapes_a_backslash_before_a_wildcard() = runBlocking<Unit> {
        val literal = repo.createSession("/tmp/a.webp", "screen", "deepseek", "路径 C:\\%")
        repo.createSession("/tmp/b.webp", "screen", "deepseek", "路径 C:\\temp")

        val results = repo.search("C:\\%").first()

        assertThat(results.map { it.id }).containsExactly(literal.id)
    }

    @Test
    fun search_orders_byUpdatedAtDescending() = runBlocking<Unit> {
        val older = repo.createSession("/tmp/a.webp", "screen", "deepseek", "勾股定理 一")
        Thread.sleep(5)
        val newer = repo.createSession("/tmp/b.webp", "screen", "deepseek", "勾股定理 二")

        val results = repo.search("勾股").first()

        assertThat(results.map { it.id }).containsExactly(newer.id, older.id).inOrder()
    }

    @Test
    fun delete_session_cascades_messages() = runBlocking<Unit> {
        val session = repo.createSession("/tmp/a.webp", "screen", "deepseek", "t")
        repo.addMessage(session.id, "user", "hi", null, null, "done")

        repo.deleteSession(session.id)

        assertThat(repo.getMessages(session.id)).isEmpty()
        assertThat(repo.getSession(session.id)).isNull()
    }

    @Test
    fun delete_session_deletes_image_file() = runBlocking<Unit> {
        val imageStore = FileImageStore(context)
        val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        val path = imageStore.saveScreenshot(bitmap, "shot-delete")
        val session = repo.createSession(path, "screen", "deepseek", "t")

        repo.deleteSession(session.id)

        assertThat(File(path).exists()).isFalse()
    }

    @Test
    fun addMessage_bumpsSessionUpdatedAt() = runBlocking<Unit> {
        val session = repo.createSession("/tmp/a.webp", "screen", "deepseek", "t")
        Thread.sleep(5)

        repo.addMessage(session.id, "user", "hi", null, null, "done")

        assertThat(repo.getSession(session.id)!!.updatedAt).isGreaterThan(session.updatedAt)
    }

    @Test
    fun updateMessage_changesFieldsAndBumpsSessionUpdatedAt() = runBlocking<Unit> {
        val session = repo.createSession("/tmp/a.webp", "screen", "deepseek", "t")
        val message = repo.addMessage(session.id, "assistant", "partial", null, "deepseek", "streaming")
        Thread.sleep(5)

        repo.updateMessage(message.id, "full", "reasoning", "done")

        val stored = repo.getMessages(session.id).single()
        assertThat(stored.content).isEqualTo("full")
        assertThat(stored.reasoning).isEqualTo("reasoning")
        assertThat(stored.status).isEqualTo("done")
        assertThat(repo.getSession(session.id)!!.updatedAt).isGreaterThan(message.createdAt)
    }

    @Test
    fun updateSessionTitle_updatesTitle() = runBlocking<Unit> {
        val session = repo.createSession("/tmp/a.webp", "screen", "deepseek", "old")

        repo.updateSessionTitle(session.id, "new title")

        assertThat(repo.getSession(session.id)!!.title).isEqualTo("new title")
    }

    @Test
    fun observeMessages_returnsOnlyMessagesOfSession() = runBlocking<Unit> {
        val first = repo.createSession("/tmp/a.webp", "screen", "deepseek", "a")
        val second = repo.createSession("/tmp/b.webp", "screen", "deepseek", "b")
        repo.addMessage(first.id, "user", "one", null, null, "done")
        repo.addMessage(second.id, "user", "two", null, null, "done")

        val messages = repo.observeMessages(first.id).first()

        assertThat(messages.map { it.content }).containsExactly("one")
    }

    @Test
    fun clearAll_removesSessionsMessagesAndImages() = runBlocking<Unit> {
        val imageStore = FileImageStore(context)
        val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        val path = imageStore.saveScreenshot(bitmap, "shot-clear")
        val session = repo.createSession(path, "screen", "deepseek", "t")
        repo.addMessage(session.id, "user", "hi", null, null, "done")

        repo.clearAll()

        assertThat(repo.observeSessions().first()).isEmpty()
        assertThat(repo.getMessages(session.id)).isEmpty()
        assertThat(File(path).exists()).isFalse()
    }
}
