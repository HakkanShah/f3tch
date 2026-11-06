package com.f3tch.core.common.net

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * Per-host circuit breaker.
 *
 * The point is battery, not just politeness: once an API is failing, every
 * further attempt costs a radio wake-up for nothing. After [failureThreshold]
 * consecutive failures the circuit opens for [openDuration] and f3tch stops
 * trying; one probe is then allowed through (half-open) before the circuit
 * fully closes again.
 */
class CircuitBreaker(
    private val failureThreshold: Int = 5,
    private val openDuration: Duration = 15.minutes,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    enum class State { CLOSED, OPEN, HALF_OPEN }

    private val mutex = Mutex()
    private var consecutiveFailures = 0

    /**
     * When the circuit opened, or null if it is closed.
     *
     * Nullable rather than a `0L` sentinel: `0` is a legitimate instant for an
     * injected clock, and conflating "never opened" with "opened at epoch"
     * made the breaker silently refuse to open in exactly that case.
     */
    private var openedAtMillis: Long? = null
    private var probeInFlight = false

    suspend fun state(): State = mutex.withLock { stateLocked() }

    /** True when a request may proceed. */
    suspend fun allowRequest(): Boolean = mutex.withLock {
        when (stateLocked()) {
            State.CLOSED -> true
            State.OPEN -> false
            State.HALF_OPEN -> {
                if (probeInFlight) {
                    false
                } else {
                    probeInFlight = true
                    true
                }
            }
        }
    }

    suspend fun recordSuccess() = mutex.withLock {
        consecutiveFailures = 0
        openedAtMillis = null
        probeInFlight = false
    }

    suspend fun recordFailure() = mutex.withLock {
        probeInFlight = false
        consecutiveFailures++
        if (consecutiveFailures >= failureThreshold) {
            openedAtMillis = clock()
        }
    }

    /** Remaining time until the circuit will admit a probe, or null if closed. */
    suspend fun retryAfter(): Duration? = mutex.withLock {
        val openedAt = openedAtMillis ?: return@withLock null
        if (stateLocked() != State.OPEN) return@withLock null
        val elapsed = clock() - openedAt
        (openDuration.inWholeMilliseconds - elapsed).coerceAtLeast(0L).milliseconds
    }

    private fun stateLocked(): State {
        val openedAt = openedAtMillis ?: return State.CLOSED
        val elapsed = clock() - openedAt
        return if (elapsed >= openDuration.inWholeMilliseconds) State.HALF_OPEN else State.OPEN
    }
}
