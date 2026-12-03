package com.jacob.answerassistant.di

import android.content.Context
import com.jacob.answerassistant.BuildConfig
import com.jacob.answerassistant.update.ApkInstaller
import com.jacob.answerassistant.update.SharedPreferencesUpdateCheckStore
import com.jacob.answerassistant.update.UpdateCheckStore
import com.jacob.answerassistant.update.UpdateChecker
import com.jacob.answerassistant.update.UpdateInstaller
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import okhttp3.OkHttpClient

/**
 * Marks the update client. The AI client deliberately disables redirects; update traffic must
 * follow GitHub's redirects and use its own timeouts, so the two clients cannot share a binding.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UpdateHttpClient

@Module
@InstallIn(SingletonComponent::class)
object UpdateModule {

    @Provides
    @Singleton
    @UpdateHttpClient
    fun provideUpdateHttpClient(): OkHttpClient = UpdateChecker.createHttpClient()

    @Provides
    @Singleton
    fun provideUpdateChecker(@UpdateHttpClient httpClient: OkHttpClient): UpdateChecker =
        UpdateChecker(
            httpClient = httpClient,
            currentVersion = BuildConfig.VERSION_NAME,
        )

    @Provides
    @Singleton
    fun provideUpdateCheckStore(
        @ApplicationContext context: Context,
    ): UpdateCheckStore = SharedPreferencesUpdateCheckStore(context)

    @Provides
    @Singleton
    fun provideApkInstaller(installer: UpdateInstaller): ApkInstaller = installer

    @Provides
    fun provideClock(): Clock = Clock.systemUTC()
}
