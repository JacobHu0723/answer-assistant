package com.jacob.answerassistant.di

import com.jacob.answerassistant.permission.AndroidCaptureServiceStarter
import com.jacob.answerassistant.permission.CaptureServiceStarter
import com.jacob.answerassistant.permission.PermissionChecker
import com.jacob.answerassistant.permission.PermissionCoordinator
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
    abstract fun bindCaptureServiceStarter(
        starter: AndroidCaptureServiceStarter,
    ): CaptureServiceStarter
}
