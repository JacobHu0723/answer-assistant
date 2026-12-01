package com.jacob.answerassistant.session.di

import com.jacob.answerassistant.session.AndroidImageEncoder
import com.jacob.answerassistant.session.ImageEncoder
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object SessionModule {

    /**
     * Application-scoped scope for session work. A [SupervisorJob] keeps one failed
     * stream from cancelling unrelated session jobs.
     */
    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideImageEncoder(): ImageEncoder = AndroidImageEncoder()
}
