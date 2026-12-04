package com.jacob.answerassistant.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [SessionEntity::class, MessageEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class AnswerDatabase : RoomDatabase() {

    abstract fun sessionDao(): SessionDao

    abstract fun messageDao(): MessageDao
}

/**
 * v1 → v2: sessions gain the recognized question text that titles the history card. Existing rows
 * predate the answer's `【题目】` header, so they keep an empty question and their answer-derived
 * title.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sessions ADD COLUMN question TEXT NOT NULL DEFAULT ''")
    }
}
