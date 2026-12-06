package com.jacob.answerassistant.data.di

import android.content.Context
import androidx.room.Room
import com.jacob.answerassistant.data.db.AnswerDatabase
import com.jacob.answerassistant.data.db.MIGRATION_1_2
import com.jacob.answerassistant.data.db.MessageDao
import com.jacob.answerassistant.data.db.SessionDao
import com.jacob.answerassistant.data.image.FileImageStore
import com.jacob.answerassistant.data.image.ImageStore
import com.jacob.answerassistant.data.onboarding.DragHintSeenStore
import com.jacob.answerassistant.data.onboarding.SharedPreferencesDragHintSeenStore
import com.jacob.answerassistant.data.repository.SessionRepository
import com.jacob.answerassistant.data.repository.SessionStore
import com.jacob.answerassistant.data.secure.ApiKeyStore
import com.jacob.answerassistant.data.secure.SecureKeyStore
import com.jacob.answerassistant.data.settings.SettingsSource
import com.jacob.answerassistant.data.settings.SettingsStore
import com.jacob.answerassistant.data.settings.SettingsWriter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AnswerDatabase =
        Room.databaseBuilder(context, AnswerDatabase::class.java, DATABASE_NAME)
            .addMigrations(MIGRATION_1_2)
            .build()

    @Provides
    fun provideSessionDao(database: AnswerDatabase): SessionDao = database.sessionDao()

    @Provides
    fun provideMessageDao(database: AnswerDatabase): MessageDao = database.messageDao()

    @Provides
    @Singleton
    fun provideImageStore(@ApplicationContext context: Context): ImageStore = FileImageStore(context)

    @Provides
    @Singleton
    fun provideSessionStore(
        sessionDao: SessionDao,
        messageDao: MessageDao,
        imageStore: ImageStore,
    ): SessionStore = SessionRepository(sessionDao, messageDao, imageStore)

    @Provides
    @Singleton
    fun provideSecureKeyStore(@ApplicationContext context: Context): SecureKeyStore =
        SecureKeyStore(context)

    @Provides
    @Singleton
    fun provideApiKeyStore(secureKeyStore: SecureKeyStore): ApiKeyStore = secureKeyStore

    @Provides
    @Singleton
    fun provideSettingsStore(@ApplicationContext context: Context): SettingsStore =
        SettingsStore(context)

    @Provides
    @Singleton
    fun provideSettingsSource(settingsStore: SettingsStore): SettingsSource = settingsStore

    @Provides
    @Singleton
    fun provideSettingsWriter(settingsStore: SettingsStore): SettingsWriter = settingsStore

    @Provides
    @Singleton
    fun provideDragHintSeenStore(
        @ApplicationContext context: Context,
    ): DragHintSeenStore = SharedPreferencesDragHintSeenStore(context)

    private const val DATABASE_NAME = "answer_assistant.db"
}
