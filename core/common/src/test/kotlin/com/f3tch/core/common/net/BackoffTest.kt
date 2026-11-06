package com.f3tch.core.common.net

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class BackoffTest {

    @Test
    fun `delay grows with attempt number`() {
        // Seeded so the jitter is deterministic; with full jitter the *ceiling*
        // grows, which is what this checks across many samples.
        val backoff = Backoff(base = 100.milliseconds, random = Random(7))
        val first = (1..200).maxOf { backoff.delayFor(1).inWholeMilliseconds }
        val fourth = (1..200).maxOf { backoff.delayFor(4).inWholeMilliseconds }
        assertThat(fourth).isGreaterThan(first)
    }

    @Test
    fun `delay is capped`() {
        val backoff = Backoff(base = 1.seconds, max = 5.seconds, random = Random(1))
        repeat(50) {
            assertThat(backoff.delayFor(20).inWholeMilliseconds).isAtMost(5_000)
        }
    }

    @Test
    fun `never returns zero so retries cannot spin`() {
        val backoff = Backoff(base = 500.milliseconds, random = Random(3))
        repeat(200) { attempt ->
            assertThat(backoff.delayFor(1 + attempt % 5).inWholeMilliseconds).isGreaterThan(0)
        }
    }

    @Test
    fun `server retry-after overrides the computed delay`() {
        val backoff = Backoff(base = 100.milliseconds, max = 10.seconds)
        // The server's instruction wins, even though the computed delay for
        // attempt 1 would be far shorter.
        assertThat(backoff.delayFor(1, retryAfter = 7.seconds)).isEqualTo(7.seconds)
    }

    @Test
    fun `retry-after is still capped by max`() {
        val backoff = Backoff(max = 30.seconds)
        assertThat(backoff.delayFor(1, retryAfter = 10.seconds)).isEqualTo(10.seconds)
        assertThat(backoff.delayFor(1, retryAfter = 120.seconds)).isEqualTo(30.seconds)
    }

    @Test
    fun `attempt must be one-based`() {
        val backoff = Backoff()
        runCatching { backoff.delayFor(0) }.let { assertThat(it.isFailure).isTrue() }
    }

    @Test
    fun `retryable statuses are classified correctly`() {
        assertThat(RetryableStatus.isRetryable(429)).isTrue()
        assertThat(RetryableStatus.isRetryable(503)).isTrue()
        assertThat(RetryableStatus.isRetryable(500)).isTrue()
        // A plain 403 is a permission failure, not a transient one. Retrying
        // it is how an app gets its quota revoked.
        assertThat(RetryableStatus.isRetryable(403)).isFalse()
        assertThat(RetryableStatus.isRetryable(404)).isFalse()
        assertThat(RetryableStatus.isRetryable(200)).isFalse()
    }

    @Test
    fun `quota-flavoured 403 bodies are recognised`() {
        assertThat(
            RetryableStatus.isRateLimitFlavoured403(
                """{"error":{"errors":[{"reason":"userRateLimitExceeded"}]}}""",
            ),
        ).isTrue()
        assertThat(
            RetryableStatus.isRateLimitFlavoured403("""{"error":{"status":"PERMISSION_DENIED"}}"""),
        ).isFalse()
        assertThat(RetryableStatus.isRateLimitFlavoured403(null)).isFalse()
    }

    @Test
    fun `retry-after parses delta seconds and http dates`() {
        assertThat(RetryAfter.parse("120")).isEqualTo(120.seconds)
        assertThat(RetryAfter.parse(null)).isNull()
        assertThat(RetryAfter.parse("")).isNull()
        assertThat(RetryAfter.parse("-5")).isNull()
        assertThat(RetryAfter.parse("not a date")).isNull()

        // An HTTP date is resolved relative to the supplied "now".
        val parsed = RetryAfter.parse(
            "Wed, 21 Oct 2026 07:28:00 GMT",
            nowMillis = 1_761_031_680_000L - 60_000L,
        )
        assertThat(parsed).isNotNull()
    }
}
