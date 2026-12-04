package com.jacob.answerassistant.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {

    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC")
    fun observeSessions(): Flow<List<SessionEntity>>

    /**
     * Matches either the session title or the content of any of its messages.
     *
     * The caller escapes `\`, `%` and `_` in [q]; `ESCAPE '\'` makes them literal instead of
     * acting as LIKE wildcards.
     */
    @Query(
        "SELECT DISTINCT s.* FROM sessions s " +
            "LEFT JOIN messages m ON m.sessionId = s.id " +
            "WHERE s.title LIKE '%' || :q || '%' ESCAPE '\\' " +
            "OR m.content LIKE '%' || :q || '%' ESCAPE '\\' " +
            "ORDER BY s.updatedAt DESC",
    )
    fun search(q: String): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun getSession(id: String): SessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: SessionEntity)

    @Query("UPDATE sessions SET updatedAt = :updatedAt WHERE id = :id")
    suspend fun touchSession(id: String, updatedAt: Long)

    @Query("UPDATE sessions SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateTitle(id: String, title: String, updatedAt: Long)

    @Query("UPDATE sessions SET question = :question WHERE id = :id")
    suspend fun updateQuestion(id: String, question: String)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteSession(id: String)

    @Query("DELETE FROM sessions")
    suspend fun deleteAllSessions()
}
