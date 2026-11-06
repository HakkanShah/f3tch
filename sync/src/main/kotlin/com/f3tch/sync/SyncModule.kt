package com.f3tch.sync

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
interface SyncModule {
    @Binds
    fun permissionChecker(impl: AndroidPermissionChecker): SyncPermissionChecker
}
