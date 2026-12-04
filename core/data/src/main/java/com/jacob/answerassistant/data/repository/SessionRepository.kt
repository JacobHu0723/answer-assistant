package com.jacob.answerassistant.data.repository

import com.jacob.answerassistant.data.db.MessageDao
import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionDao
import com.jacob.answerassistant.data.db.SessionEntity
import com.jacob.answerassistant.data.image.ImageStore
import java.util.UUID
import kotlinx.coroutines.flow.Flow

class SessionRepository(
    private val sessionDao: SessionDao,
    private val messageDao: MessageDao,
    private val imageStore: ImageStore,
) : SessionStore {

    override fun observeSessions(): Flow<List<SessionEntity>> = sessionDao.observeSessions()

    override fun search(q: String): Flow<List<SessionEntity>> = sessionDao.search(q.escapeLike())

    override fun observeMessages(sessionId: String): Flow<List<MessageEntity>> =
        messageDao.observeMessages(sessionId)

    override suspend fun getSession(id: String): SessionEntity? = sessionDao.getSession(id)

    override suspend fun getMessages(id: String): List<MessageEntity> = messageDao.getMessages(id)

    override suspend fun createSession(
        imagePath: String,
        source: String,
        modelId: String,
        title: String,
    ): SessionEntity {
        val now = System.currentTimeMillis()
        val session = SessionEntity(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            updatedAt = now,
            source = source,
            imagePath = imagePath,
            title = title,
            modelId = modelId,
        )
        sessionDao.insertSession(session)
        return session
    }

    override suspend fun addMessage(
        sessionId: String,
        role: String,
        content: String,
        reasoning: String?,
        modelId: String?,
        status: String,
    ): MessageEntity {
        val message = MessageEntity(
            id = UUID.randomUUID().toString(),
            sessionId = sessionId,
            role = role,
            content = content,
            reasoning = reasoning,
            modelId = modelId,
            status = status,
            createdAt = System.currentTimeMillis(),
        )
        messageDao.insertMessage(message)
        sessionDao.touchSession(sessionId, System.currentTimeMillis())
        return message
    }

    override suspend fun updateMessage(
        id: String,
        content: String,
        reasoning: String?,
        status: String,
    ) {
        messageDao.updateMessage(id, content, reasoning, status)
        messageDao.sessionIdForMessage(id)?.let { sessionId ->
            sessionDao.touchSession(sessionId, System.currentTimeMillis())
        }
    }

    override suspend fun updateSessionTitle(id: String, title: String) {
        sessionDao.updateTitle(id, title, System.currentTimeMillis())
    }

    override suspend fun updateSessionQuestion(id: String, question: String) {
        sessionDao.updateQuestion(id, question)
    }

    override suspend fun markStreamingMessagesStopped(): Int =
        messageDao.markStreamingMessagesStopped()

    override suspend fun deleteSession(id: String) {
        val session = sessionDao.getSession(id) ?: return
        sessionDao.deleteSession(id)
        imageStore.delete(session.imagePath)
    }

    override suspend fun clearAll() {
        messageDao.deleteAllMessages()
        sessionDao.deleteAllSessions()
        imageStore.deleteAll()
    }
}

/**
 * Escapes the LIKE metacharacters so a user query is matched literally under `ESCAPE '\'`.
 * The backslash is escaped first so the backslashes added for `%` and `_` stay intact.
 */
private fun String.escapeLike(): String = replace("\\", "\\\\")
    .replace("%", "\\%")
    .replace("_", "\\_")
