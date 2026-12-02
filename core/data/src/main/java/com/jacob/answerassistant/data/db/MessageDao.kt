package com.jacob.answerassistant.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, rowid ASC")
    fun observeMessages(sessionId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY createdAt ASC, rowid ASC")
    suspend fun getMessages(sessionId: String): List<MessageEntity>

    @Query("SELECT sessionId FROM messages WHERE id = :id")
    suspend fun sessionIdForMessage(id: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Query("UPDATE messages SET content = :content, reasoning = :reasoning, status = :status WHERE id = :id")
    suspend fun updateMessage(id: String, content: String, reasoning: String?, status: String)

    /** Marks rows left `streaming` by a process death as interrupted (Spec §7.6). */
    @Query("UPDATE messages SET status = 'stopped' WHERE status = 'streaming'")
    suspend fun markStreamingMessagesStopped(): Int

    @Query("DELETE FROM messages")
    suspend fun deleteAllMessages()
}
