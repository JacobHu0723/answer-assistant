package com.jacob.answerassistant.di

import android.os.Build
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier

/** Marks the injected platform API level, so tests can pin it instead of the device value. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SdkInt

/** Provides [Build.VERSION.SDK_INT] for features that depend on the platform version. */
@Module
@InstallIn(SingletonComponent::class)
object SdkIntModule {

    @Provides
    @SdkInt
    fun provideSdkInt(): Int = Build.VERSION.SDK_INT
}
