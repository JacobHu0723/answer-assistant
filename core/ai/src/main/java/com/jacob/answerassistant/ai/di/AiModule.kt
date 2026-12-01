package com.jacob.answerassistant.ai.di

import com.jacob.answerassistant.ai.AiClient
import com.jacob.answerassistant.ai.OpenAiCompatibleClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object AiModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder().build()

    @Provides
    @Singleton
    fun provideAiClient(httpClient: OkHttpClient): AiClient = OpenAiCompatibleClient(httpClient)
}
