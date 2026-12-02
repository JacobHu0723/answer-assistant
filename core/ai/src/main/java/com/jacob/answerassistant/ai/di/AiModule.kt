package com.jacob.answerassistant.ai.di

import com.jacob.answerassistant.ai.AiClient
import com.jacob.answerassistant.ai.OpenAiCompatibleClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object AiModule {

    /**
     * Streaming needs a long read timeout: a reasoning model may stay silent for
     * well over OkHttp's 10s default before its first SSE chunk. `callTimeout` is
     * disabled because the total stream duration is unbounded.
     */
    fun createHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        // A redirect must not replay a screenshot-bearing POST to another endpoint, and a failed
        // call must not be silently retried and charged twice (M3).
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = createHttpClient()

    @Provides
    @Singleton
    fun provideAiClient(httpClient: OkHttpClient): AiClient = OpenAiCompatibleClient(httpClient)
}
