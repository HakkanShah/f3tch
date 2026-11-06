package com.f3tch.core.network

import com.f3tch.core.common.concurrent.TokenBucket
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.net.CircuitBreaker
import com.f3tch.core.common.net.RetryAfter
import com.f3tch.core.common.net.RetryableStatus
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds

/**
 * Holds f3tch inside each API's rate limit, and gets out of the way when an
 * API says to stop.
 *
 * ### Three mechanisms, in order
 *
 *  1. **Circuit breaker.** If a host has failed repeatedly, requests are
 *     rejected locally without touching the radio. This is a battery measure
 *     as much as a politeness one: retrying a dead API costs a wake-up each
 *     time for a guaranteed failure.
 *  2. **Token bucket.** Suspends until a permit is available, so the sustained
 *     rate cannot exceed [ApiHost.requestsPerSecond] however many callers
 *     there are.
 *  3. **Server override.** A 429 or a rate-limit-flavoured 403 drains the
 *     bucket for the duration the server asked for. The server's opinion of
 *     our rate always beats our local estimate.
 *
 * ### `runBlocking` here is correct, not a shortcut
 *
 * OkHttp's interceptor chain is synchronous by design and already runs on a
 * dispatcher thread that is expected to block on I/O. The alternative — a
 * suspending HTTP layer — would mean reimplementing the call stack to avoid
 * blocking a thread that is going to block on the socket anyway.
 */
@Singleton
class RateLimitInterceptor @Inject constructor() : Interceptor {

    private val buckets = HashMap<ApiHost, TokenBucket>()
    private val breakers = HashMap<ApiHost, CircuitBreaker>()
    private val lock = Any()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val apiHost = ApiHost.forHost(request.url.host)
            ?: return chain.proceed(request) // not a host we govern

        val bucket = bucketFor(apiHost)
        val breaker = breakerFor(apiHost)

        return runBlocking {
            if (!breaker.allowRequest()) {
                val retryAfter = breaker.retryAfter()
                throw RateLimitedException(
                    host = apiHost,
                    retryAfterMillis = retryAfter?.inWholeMilliseconds ?: 0L,
                    message = "circuit open for ${apiHost.host}",
                )
            }

            bucket.acquire()

            val response = try {
                chain.proceed(request)
            } catch (e: IOException) {
                breaker.recordFailure()
                throw e
            }

            when {
                response.code == RetryableStatus.TOO_MANY_REQUESTS -> {
                    val advised = RetryAfter.parse(response.header("Retry-After"))
                        ?: DEFAULT_PENALTY
                    bucket.penalize(advised)
                    breaker.recordFailure()
                    F3tchLog.w(
                        TAG,
                        "429 from ${apiHost.host}; holding off ${advised.inWholeSeconds}s",
                    )
                }

                response.code == 403 -> {
                    // A 403 is ambiguous: it is either a genuine permission
                    // failure (do not retry, surface to the user) or Google's
                    // way of signalling quota exhaustion (back off). Only the
                    // body distinguishes them, so it has to be peeked —
                    // without consuming it, hence `peekBody`.
                    val body = runCatching { response.peekBody(PEEK_BYTES).string() }.getOrNull()
                    if (RetryableStatus.isRateLimitFlavoured403(body)) {
                        bucket.penalize(DEFAULT_PENALTY)
                        breaker.recordFailure()
                        F3tchLog.w(TAG, "quota 403 from ${apiHost.host}")
                    } else {
                        breaker.recordSuccess() // the API is healthy; we are not authorised
                    }
                }

                RetryableStatus.isRetryable(response.code) -> breaker.recordFailure()

                else -> breaker.recordSuccess()
            }

            response
        }
    }

    private fun bucketFor(host: ApiHost): TokenBucket = synchronized(lock) {
        buckets.getOrPut(host) {
            TokenBucket(permitsPerSecond = host.requestsPerSecond, burst = host.burst)
        }
    }

    private fun breakerFor(host: ApiHost): CircuitBreaker = synchronized(lock) {
        breakers.getOrPut(host) { CircuitBreaker() }
    }

    private companion object {
        const val TAG = "RateLimit"
        val DEFAULT_PENALTY = 60_000.milliseconds
        const val PEEK_BYTES = 2048L
    }
}

/**
 * Thrown instead of making a call that would exceed a limit.
 *
 * An exception rather than a synthetic error response: a caller must not be
 * able to mistake "we declined to ask" for "the server said no", and
 * [retryAfterMillis] is what the sync orchestrator persists so the next pass
 * waits rather than retrying immediately.
 */
class RateLimitedException(
    val host: ApiHost,
    val retryAfterMillis: Long,
    message: String,
) : IOException(message)
