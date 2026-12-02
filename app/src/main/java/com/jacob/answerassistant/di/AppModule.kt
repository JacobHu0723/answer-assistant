package com.jacob.answerassistant.di

import com.jacob.answerassistant.image.AlbumImageDecoder
import com.jacob.answerassistant.image.AndroidAlbumImageDecoder
import com.jacob.answerassistant.permission.AndroidCaptureServiceStarter
import com.jacob.answerassistant.permission.AndroidPermissionStatusProvider
import com.jacob.answerassistant.permission.CaptureServiceStarter
import com.jacob.answerassistant.permission.PermissionChecker
import com.jacob.answerassistant.permission.PermissionCoordinator
import com.jacob.answerassistant.permission.PermissionStatusProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Binds the app-level permission helpers that the launch ViewModel depends on (R40). */
@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {

    @Binds
    @Singleton
    abstract fun bindPermissionChecker(coordinator: PermissionCoordinator): PermissionChecker

    @Binds
    @Singleton
    abstract fun bindPermissionStatusProvider(
        provider: AndroidPermissionStatusProvider,
    ): PermissionStatusProvider

    @Binds
    @Singleton
    abstract fun bindCaptureServiceStarter(
        starter: AndroidCaptureServiceStarter,
    ): CaptureServiceStarter

    @Binds
    @Singleton
    abstract fun bindAlbumImageDecoder(decoder: AndroidAlbumImageDecoder): AlbumImageDecoder
}
