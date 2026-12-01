package com.jacob.answerassistant.overlay.di

import com.jacob.answerassistant.capture.CaptureBlocker
import com.jacob.answerassistant.overlay.OverlayController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Binds the overlay controller as the capture blocker (Task 8 declared the interface). */
@Module
@InstallIn(SingletonComponent::class)
abstract class OverlayModule {

    @Binds
    @Singleton
    abstract fun bindCaptureBlocker(controller: OverlayController): CaptureBlocker
}
