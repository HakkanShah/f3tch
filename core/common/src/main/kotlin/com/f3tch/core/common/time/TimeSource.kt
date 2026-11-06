package com.f3tch.core.common.time

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Injectable clock.
 *
 * Ranking, TTL handling, sync scheduling and rate limiting are all
 * time-dependent, and all of them need to be unit-testable without sleeping.
 * Nothing in f3tch calls `System.currentTimeMillis()` directly outside this
 * file and the few places that must read the monotonic clock inline.
 */
interface TimeSource {
    /** Wall clock, epoch millis. Can jump; use for content timestamps. */
    fun nowMillis(): Long

    /** Monotonic nanos. Never jumps; use for measuring durations. */
    fun elapsedNanos(): Long
}

@Singleton
class SystemTimeSource @Inject constructor() : TimeSource {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun elapsedNanos(): Long = System.nanoTime()
}

/** Deterministic [TimeSource] for tests. */
class FakeTimeSource(
    private var now: Long = 0L,
    private var nanos: Long = 0L,
) : TimeSource {
    override fun nowMillis(): Long = now
    override fun elapsedNanos(): Long = nanos

    fun advanceMillis(delta: Long) {
        now += delta
        nanos += delta * 1_000_000L
    }

    fun setNow(millis: Long) {
        now = millis
    }
}
