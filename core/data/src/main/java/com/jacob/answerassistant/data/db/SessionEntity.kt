package com.jacob.answerassistant.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One answer session created from a single screenshot.
 */
@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val createdAt: Long,
    val updatedAt: Long,
    val source: String,
    val imagePath: String,
    val title: String,
    val modelId: String,
    /**
     * The question text the model recognized in the screenshot, as it appeared in the answer's
     * `【题目】` header. Empty for sessions captured before the header existed and for album
     * imports that carry no recognized question.
     */
    val question: String = "",
)
