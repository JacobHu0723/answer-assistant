package com.jacob.answerassistant.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.jacob.answerassistant.data.db.AnswerDatabase
import com.jacob.answerassistant.data.db.MIGRATION_1_2
import com.jacob.answerassistant.data.db.SessionEntity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * v1 sessions predate the recognized-question column. Upgrading must keep every saved row and its
 * answer-derived title, with an empty question until the next capture fills it (no data loss on
 * the user's existing history).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnswerDatabaseMigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** A v1 database file with one saved session, as the previous release left it. */
    private fun createV1Database(name: String): SupportSQLiteDatabase {
        val file = File(context.cacheDir, name).also { it.delete() }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(file.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE sessions (id TEXT NOT NULL PRIMARY KEY, createdAt INTEGER NOT NULL, " +
                                "updatedAt INTEGER NOT NULL, source TEXT NOT NULL, imagePath TEXT NOT NULL, " +
                                "title TEXT NOT NULL, modelId TEXT NOT NULL)",
                        )
                        db.execSQL(
                            "CREATE TABLE messages (id TEXT NOT NULL PRIMARY KEY, sessionId TEXT NOT NULL, " +
                                "role TEXT NOT NULL, content TEXT NOT NULL, reasoning TEXT, modelId TEXT, " +
                                "status TEXT NOT NULL, createdAt INTEGER NOT NULL)",
                        )
                        db.execSQL(
                            "INSERT INTO sessions (id, createdAt, updatedAt, source, imagePath, title, modelId) " +
                                "VALUES ('s1', 1, 2, 'screen', 'history/a.webp', '答案：A', 'deepseek')",
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        return helper.writableDatabase
    }

    @Test
    fun migrating_from_v1_keeps_sessions_and_defaults_the_question() {
        val db = createV1Database("migration-v1.db")
        try {
            MIGRATION_1_2.migrate(db)

            db.query("SELECT title, question FROM sessions WHERE id = 's1'").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("答案：A")
                assertThat(cursor.getString(1)).isEmpty()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun a_fresh_database_round_trips_the_question() = runBlocking<Unit> {
        val db = Room.inMemoryDatabaseBuilder(context, AnswerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            db.sessionDao().insertSession(
                SessionEntity(
                    id = "s1",
                    createdAt = 1,
                    updatedAt = 1,
                    source = "screen",
                    imagePath = "",
                    title = "解方程",
                    modelId = "deepseek",
                    question = "解方程 x² − 5x + 6 = 0",
                ),
            )

            assertThat(db.sessionDao().getSession("s1")?.question)
                .isEqualTo("解方程 x² − 5x + 6 = 0")

            db.sessionDao().updateQuestion("s1", "求 ∫ x·e^(2x) dx")
            assertThat(db.sessionDao().getSession("s1")?.question)
                .isEqualTo("求 ∫ x·e^(2x) dx")
        } finally {
            db.close()
        }
    }
}
