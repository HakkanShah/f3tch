package com.f3tch.core.common.concurrent

import javax.inject.Qualifier

/**
 * Injected dispatchers, so every suspending boundary is explicit and tests can
 * substitute a scheduler. Nothing in f3tch calls `Dispatchers.X` directly.
 */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class Dispatcher(val kind: F3tchDispatcher)

enum class F3tchDispatcher {
    /** Disk, ContentResolver, network. */
    IO,

    /** Ranking, text processing, merging result lists. */
    DEFAULT,

    /** Touch handling and window work that must not hop threads. */
    MAIN_IMMEDIATE,
}

/** Application-scoped coroutine scope for fire-and-forget work. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class ApplicationScope
