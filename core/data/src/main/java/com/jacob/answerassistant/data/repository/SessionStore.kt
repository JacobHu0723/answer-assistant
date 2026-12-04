package com.jacob.answerassistant.data.repository

import com.jacob.answerassistant.data.db.MessageEntity
import com.jacob.answerassistant.data.db.SessionEntity
import kotlinx.coroutines.flow.Flow

interface SessionStore {

    fun observeSessions(): Flow<List<SessionEntity>>

    fun search(q: String): Flow<List<SessionEntity>>

    fun observeMessages(sessionId: String): Flow<List<MessageEntity>>

    suspend fun getSession(id: String): SessionEntity?

    suspend fun getMessages(id: String): List<MessageEntity>

    suspend fun createSession(
        imagePath: String,
        source: String,
        modelId: String,
        title: String,
    ): SessionEntity

    suspend fun addMessage(
        sessionId: String,
        role: String,
        content: String,
        reasoning: String?,
        modelId: String?,
        status: String,
    ): MessageEntity

    suspend fun updateMessage(
        id: String,
        content: String,
        reasoning: String?,
        status: String,
    )

    suspend fun updateSessionTitle(id: String, title: String)

    /** Stores the question text recognized in the screenshot (the answer's `【题目】` header). */
    suspend fun updateSessionQuestion(id: String, question: String)

    /** Marks every row still `streaming` as `stopped`; called once per process at startup. */
    suspend fun markStreamingMessagesStopped(): Int

    suspend fun deleteSession(id: String)

    suspend fun clearAll()
}
