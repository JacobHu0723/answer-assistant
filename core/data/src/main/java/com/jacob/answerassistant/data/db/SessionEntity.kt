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
)
