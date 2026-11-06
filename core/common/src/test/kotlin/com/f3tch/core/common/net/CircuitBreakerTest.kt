package com.f3tch.core.common.net

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class CircuitBreakerTest {

    private class FakeClock(var millis: Long = 0L) {
        fun read(): Long = millis
    }

    @Test
    fun `stays closed below the failure threshold`() = runTest {
        val clock = FakeClock()
        val breaker = CircuitBreaker(failureThreshold = 3, clock = clock::read)
        repeat(2) { breaker.recordFailure() }
        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.CLOSED)
        assertThat(breaker.allowRequest()).isTrue()
    }

    @Test
    fun `opens at the threshold and rejects requests`() = runTest {
        val clock = FakeClock()
        val breaker = CircuitBreaker(failureThreshold = 3, clock = clock::read)
        repeat(3) { breaker.recordFailure() }
        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.OPEN)
        // This is the battery win: no radio wake-up for a call that will fail.
        assertThat(breaker.allowRequest()).isFalse()
    }

    @Test
    fun `admits exactly one probe when half open`() = runTest {
        val clock = FakeClock()
        val breaker = CircuitBreaker(
            failureThreshold = 2,
            openDuration = 10.minutes,
            clock = clock::read,
        )
        repeat(2) { breaker.recordFailure() }
        clock.millis += 10.minutes.inWholeMilliseconds

        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.HALF_OPEN)
        assertThat(breaker.allowRequest()).isTrue()
        // A second concurrent caller must not also get through, or a
        // recovering API would be hit by a thundering herd.
        assertThat(breaker.allowRequest()).isFalse()
    }

    @Test
    fun `a successful probe closes the circuit`() = runTest {
        val clock = FakeClock()
        val breaker = CircuitBreaker(failureThreshold = 2, openDuration = 5.minutes, clock = clock::read)
        repeat(2) { breaker.recordFailure() }
        clock.millis += 5.minutes.inWholeMilliseconds
        breaker.allowRequest()
        breaker.recordSuccess()

        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.CLOSED)
        assertThat(breaker.allowRequest()).isTrue()
    }

    @Test
    fun `a failed probe reopens the circuit`() = runTest {
        val clock = FakeClock()
        val breaker = CircuitBreaker(failureThreshold = 2, openDuration = 5.minutes, clock = clock::read)
        repeat(2) { breaker.recordFailure() }
        clock.millis += 5.minutes.inWholeMilliseconds
        breaker.allowRequest()
        breaker.recordFailure()

        assertThat(breaker.allowRequest()).isFalse()
    }

    @Test
    fun `success resets the failure count`() = runTest {
        val breaker = CircuitBreaker(failureThreshold = 3)
        repeat(2) { breaker.recordFailure() }
        breaker.recordSuccess()
        repeat(2) { breaker.recordFailure() }
        assertThat(breaker.state()).isEqualTo(CircuitBreaker.State.CLOSED)
    }

    @Test
    fun `retryAfter is reported only while open`() = runTest {
        val clock = FakeClock()
        val breaker = CircuitBreaker(failureThreshold = 1, openDuration = 10.minutes, clock = clock::read)
        assertThat(breaker.retryAfter()).isNull()
        breaker.recordFailure()
        assertThat(breaker.retryAfter()).isNotNull()
    }
}
