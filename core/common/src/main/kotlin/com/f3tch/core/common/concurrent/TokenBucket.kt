package com.f3tch.core.common.concurrent

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.min
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Coroutine-friendly token bucket, used to keep f3tch inside third-party API
 * rate limits rather than discovering them via 429s.
 *
 * Refill is computed lazily from elapsed time instead of being driven by a
 * timer, so an idle bucket costs nothing — important because f3tch holds one
 * bucket per API host for the entire process lifetime.
 *
 * [acquire] suspends; it never spins and never throws on contention.
 */
class TokenBucket(
    /** Sustained rate. */
    private val permitsPerSecond: Double,
    /** How much burst is allowed after an idle period. */
    private val burst: Int,
    private val clock: () -> Long = System::nanoTime,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
) {
    init {
        require(permitsPerSecond > 0) { "permitsPerSecond must be > 0" }
        require(burst > 0) { "burst must be > 0" }
    }

    private val mutex = Mutex()
    private var available: Double = burst.toDouble()
    private var lastRefillNanos: Long = clock()

    /** Suspends until [permits] tokens are available, then consumes them. */
    suspend fun acquire(permits: Int = 1) {
        require(permits in 1..burst) { "permits must be in 1..$burst" }
        while (true) {
            val wait = mutex.withLock {
                refillLocked()
                if (available >= permits) {
                    available -= permits
                    null
                } else {
                    val deficit = permits - available
                    ((deficit / permitsPerSecond).seconds)
                }
            }
            if (wait == null) return
            sleep(wait)
        }
    }

    /** Consumes [permits] if they are available right now; never suspends. */
    suspend fun tryAcquire(permits: Int = 1): Boolean = mutex.withLock {
        refillLocked()
        if (available >= permits) {
            available -= permits
            true
        } else {
            false
        }
    }

    /**
     * Drops the bucket to empty and holds it empty for [duration].
     *
     * Called when a server replies 429 with a `Retry-After`: the server's
     * opinion of our rate always wins over our local estimate.
     */
    suspend fun penalize(duration: Duration) = mutex.withLock {
        available = 0.0
        val penaltyNanos = duration.inWholeNanoseconds
        // Pushing the refill clock into the future is what holds it empty.
        lastRefillNanos = clock() + penaltyNanos
    }

    suspend fun availablePermits(): Double = mutex.withLock {
        refillLocked()
        available
    }

    private fun refillLocked() {
        val now = clock()
        val elapsedNanos = now - lastRefillNanos
        if (elapsedNanos <= 0) return
        val gained = (elapsedNanos / 1_000_000_000.0) * permitsPerSecond
        if (gained <= 0.0) return
        available = min(burst.toDouble(), available + gained)
        lastRefillNanos = now
    }
}
