package com.f3tch.core.index.di

import com.f3tch.core.index.AppSearchIndex
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.Json
import javax.inject.Qualifier
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object IndexModule {

    /**
     * Shared JSON codec.
     *
     * `ignoreUnknownKeys` so an index written by a newer build is readable by
     * an older one (downgrade via app rollback is a real scenario), and
     * `encodeDefaults = false` to keep the opaque payload columns small — they
     * are stored on every one of potentially tens of thousands of documents.
     */
    @Provides
    @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
        classDiscriminator = "t"
    }

    /**
     * AppSearch's own work already happens on its internal executor; this
     * dispatcher only covers the thin wrapping. IO rather than Default because
     * the calls can block on disk during a flush.
     */
    @Provides
    @Singleton
    @IndexDispatcher
    fun indexDispatcher(
        @Dispatcher(F3tchDispatcher.IO) io: CoroutineDispatcher,
    ): CoroutineDispatcher = io
}

@Module
@InstallIn(SingletonComponent::class)
interface IndexBindings {
    @Binds
    fun indexWriter(impl: AppSearchIndex): IndexWriter
}

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class IndexDispatcher
