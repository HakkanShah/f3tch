package com.f3tch.core.common.concurrent

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class TokenBucketTest {

    /**
     * A manually advanced clock plus a sleep that advances it.
     *
     * The bucket computes refill from elapsed time rather than from a timer,
     * which is exactly what makes it testable without waiting: the test owns
     * time, so a "60 second" penalty takes no wall-clock time at all.
     */
    private class FakeClock {
        var nanos: Long = 0L
        fun read(): Long = nanos
        fun advance(duration: Duration) {
            nanos += duration.inWholeNanoseconds
        }
    }

    private fun bucket(
        permitsPerSecond: Double,
        burst: Int,
        clock: FakeClock,
    ) = TokenBucket(
        permitsPerSecond = permitsPerSecond,
        burst = burst,
        clock = clock::read,
        sleep = { duration -> clock.advance(duration) },
    )

    @Test
    fun `starts full so an idle app can burst`() = runTest {
        val clock = FakeClock()
        val bucket = bucket(permitsPerSecond = 1.0, burst = 5, clock = clock)
        assertThat(bucket.availablePermits()).isWithin(0.001).of(5.0)
        repeat(5) { assertThat(bucket.tryAcquire()).isTrue() }
        assertThat(bucket.tryAcquire()).isFalse()
    }

    @Test
    fun `refills at the configured rate`() = runTest {
        val clock = FakeClock()
        val bucket = bucket(permitsPerSecond = 2.0, burst = 4, clock = clock)
        repeat(4) { bucket.acquire() }
        assertThat(bucket.tryAcquire()).isFalse()

        clock.advance(1.seconds)
        // Two per second, so one second buys exactly two permits.
        assertThat(bucket.availablePermits()).isWithin(0.01).of(2.0)
    }

    @Test
    fun `never refills beyond burst`() = runTest {
        val clock = FakeClock()
        val bucket = bucket(permitsPerSecond = 10.0, burst = 3, clock = clock)
        clock.advance(60.seconds)
        assertThat(bucket.availablePermits()).isWithin(0.001).of(3.0)
    }

    @Test
    fun `acquire suspends until a permit is available`() = runTest {
        val clock = FakeClock()
        val bucket = bucket(permitsPerSecond = 1.0, burst = 1, clock = clock)
        bucket.acquire()
        val before = clock.nanos
        // The fake sleep advances the clock, so this returns once enough
        // virtual time has passed rather than blocking.
        bucket.acquire()
        assertThat(clock.nanos).isGreaterThan(before)
    }

    @Test
    fun `penalize empties the bucket for the given duration`() = runTest {
        val clock = FakeClock()
        val bucket = bucket(permitsPerSecond = 5.0, burst = 5, clock = clock)
        bucket.penalize(10.seconds)

        assertThat(bucket.tryAcquire()).isFalse()
        clock.advance(5.seconds)
        // Still inside the penalty window.
        assertThat(bucket.tryAcquire()).isFalse()

        clock.advance(6.seconds)
        assertThat(bucket.tryAcquire()).isTrue()
    }

    @Test
    fun `rejects nonsensical configuration`() {
        runCatching { TokenBucket(permitsPerSecond = 0.0, burst = 1) }
            .let { assertThat(it.isFailure).isTrue() }
        runCatching { TokenBucket(permitsPerSecond = 1.0, burst = 0) }
            .let { assertThat(it.isFailure).isTrue() }
    }

    @Test
    fun `rejects a request larger than the burst`() = runTest {
        val bucket = TokenBucket(permitsPerSecond = 1.0, burst = 2)
        runCatching { bucket.acquire(3) }.let { assertThat(it.isFailure).isTrue() }
    }
}
