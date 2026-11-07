package com.f3tch.core.common.di

import com.f3tch.core.common.concurrent.ApplicationScope
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.time.SystemTimeSource
import com.f3tch.core.common.time.TimeSource
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.f3tch.core.common.log.F3tchLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface CommonBindings {
    @Binds
    fun timeSource(impl: SystemTimeSource): TimeSource
}

@Module
@InstallIn(SingletonComponent::class)
object CommonModule {

    @Provides
    @Dispatcher(F3tchDispatcher.IO)
    fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Dispatcher(F3tchDispatcher.DEFAULT)
    fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @Dispatcher(F3tchDispatcher.MAIN_IMMEDIATE)
    fun mainImmediateDispatcher(): CoroutineDispatcher = Dispatchers.Main.immediate

    /**
     * Process-lifetime scope.
     *
     * `SupervisorJob` so one failing source's sync cannot tear down every
     * other source's — and a [CoroutineExceptionHandler], which is the part
     * that is easy to omit and expensive to omit. Without it, an exception in
     * any coroutine launched on this scope reaches the thread's default
     * uncaught handler and **kills the process**. Background indexing must
     * never be able to close the app the user is looking at.
     */
    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(
        @Dispatcher(F3tchDispatcher.DEFAULT) dispatcher: CoroutineDispatcher,
    ): CoroutineScope = CoroutineScope(
        SupervisorJob() +
            dispatcher +
            CoroutineExceptionHandler { _, throwable ->
                F3tchLog.e(TAG, "uncaught exception on the application scope", throwable)
            },
    )

    private const val TAG = "CommonModule"
}
