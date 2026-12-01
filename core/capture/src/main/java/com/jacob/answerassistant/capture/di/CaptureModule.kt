package com.jacob.answerassistant.capture.di

import com.jacob.answerassistant.capture.ChoreographerFrameWaiter
import com.jacob.answerassistant.capture.FrameWaiter
import com.jacob.answerassistant.capture.MediaProjectionScreenCaptureEngine
import com.jacob.answerassistant.capture.ScreenCaptureEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds the capture engine and frame waiter. [CaptureBlocker] is bound by the overlay module, which
 * implements it.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class CaptureModule {

    @Binds
    @Singleton
    abstract fun bindScreenCaptureEngine(
        engine: MediaProjectionScreenCaptureEngine,
    ): ScreenCaptureEngine

    @Binds
    @Singleton
    abstract fun bindFrameWaiter(waiter: ChoreographerFrameWaiter): FrameWaiter
}
