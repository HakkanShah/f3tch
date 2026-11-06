package com.f3tch.core.common.net

import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * Retry delay calculation for Google API calls.
 *
 * Full jitter (`random(0, exp)`) rather than equal jitter: f3tch may have many
 * devices syncing on similar schedules, and full jitter is the variant that
 * actually de-correlates a retry storm. A server-supplied `Retry-After` always
 * overrides the computed value — guessing against an explicit instruction is
 * how an app earns a quota ban.
 */
class Backoff(
    private val base: Duration = 500.milliseconds,
    private val max: Duration = 5.minutes,
    private val multiplier: Double = 2.0,
    private val random: Random = Random.Default,
) {

    /**
     * Delay before attempt number [attempt] (1-based: attempt 1 is the first
     * *retry*, after the initial call failed).
     */
    fun delayFor(attempt: Int, retryAfter: Duration? = null): Duration {
        require(attempt >= 1) { "attempt is 1-based" }
        retryAfter?.let { return minOf(it, max) }
        val exp = base.inWholeMilliseconds * multiplier.pow(attempt - 1)
        val capped = min(exp, max.inWholeMilliseconds.toDouble())
        // Full jitter, with a floor so we never busy-retry.
        val floor = base.inWholeMilliseconds * 0.1
        val jittered = random.nextDouble(capped).coerceAtLeast(floor)
        return jittered.toLong().milliseconds
    }
}

/** HTTP status codes worth retrying. 403 only when the body says rate limit. */
object RetryableStatus {
    const val TOO_MANY_REQUESTS = 429
    private val serverErrors = setOf(500, 502, 503, 504)

    fun isRetryable(code: Int): Boolean = code == TOO_MANY_REQUESTS || code in serverErrors

    /**
     * Google's JSON APIs signal quota exhaustion as 403 with a reason of
     * `rateLimitExceeded` / `userRateLimitExceeded`. A plain 403 is a genuine
     * permission failure and must *not* be retried.
     */
    fun isRateLimitFlavoured403(body: String?): Boolean {
        if (body == null) return false
        return RATE_LIMIT_REASONS.any { body.contains(it, ignoreCase = true) }
    }

    private val RATE_LIMIT_REASONS = listOf(
        "rateLimitExceeded",
        "userRateLimitExceeded",
        "quotaExceeded",
        "backendError",
    )
}

/** Parses `Retry-After`, which may be delta-seconds or an HTTP date. */
object RetryAfter {
    fun parse(header: String?, nowMillis: Long = System.currentTimeMillis()): Duration? {
        if (header.isNullOrBlank()) return null
        val trimmed = header.trim()
        trimmed.toLongOrNull()?.let { seconds ->
            return if (seconds < 0) null else (seconds * 1000L).milliseconds
        }
        return runCatching {
            val instant = DateTimeFormatter.RFC_1123_DATE_TIME.parse(trimmed, Instant::from)
            (instant.toEpochMilli() - nowMillis).coerceAtLeast(0L).milliseconds
        }.getOrNull()
    }
}
