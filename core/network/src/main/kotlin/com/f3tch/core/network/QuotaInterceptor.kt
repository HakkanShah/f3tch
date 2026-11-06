package com.f3tch.core.network

import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.database.dao.ApiQuotaDao
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Enforces a persistent daily request budget per API.
 *
 * ### Why this is separate from the token bucket
 *
 * A token bucket bounds the *rate*; it does nothing about the *total*. A bug
 * that retries once a second all day stays politely inside 2 requests/second
 * while making 86,400 calls — enough to exhaust a project quota and get an
 * app's API access suspended. The budget makes that failure mode bounded.
 *
 * It is stored in Room rather than in memory precisely because the dangerous
 * cases involve the process restarting: a crash loop that re-syncs on every
 * start would reset an in-memory counter every time.
 *
 * The window is a UTC day, computed by truncation rather than by scheduling a
 * reset, so there is no timer to miss and nothing to do when the device is
 * off at midnight.
 */
@Singleton
class QuotaInterceptor @Inject constructor(
    private val quotaDao: ApiQuotaDao,
    private val time: TimeSource,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val apiHost = ApiHost.forHost(request.url.host) ?: return chain.proceed(request)

        val windowStart = currentWindowStart()
        val allowed = runBlocking {
            runCatching {
                quotaDao.tryConsume(
                    host = apiHost.host,
                    windowStartMillis = windowStart,
                    limit = apiHost.dailyBudget,
                    amount = 1,
                )
            }.getOrElse {
                // A database failure must not become an open-ended licence to
                // call the API, but it also must not permanently break sync.
                // Allowing the request is the lesser risk: the token bucket
                // still bounds the rate.
                F3tchLog.w(TAG, "quota ledger unavailable; allowing request", it)
                true
            }
        }

        if (!allowed) {
            throw RateLimitedException(
                host = apiHost,
                retryAfterMillis = windowStart + DAY_MILLIS - time.nowMillis(),
                message = "daily budget of ${apiHost.dailyBudget} spent for ${apiHost.host}",
            )
        }

        return chain.proceed(request)
    }

    private fun currentWindowStart(): Long {
        val now = time.nowMillis()
        return now - (now % DAY_MILLIS)
    }

    private companion object {
        const val TAG = "Quota"
        val DAY_MILLIS = TimeUnit.DAYS.toMillis(1)
    }
}
