package com.f3tch.core.network

import com.f3tch.core.common.log.F3tchLog
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Attaches the bearer token, and re-attaches a fresh one on a 401.
 *
 * ### Why this is an interceptor and not an `Authenticator`
 *
 * OkHttp's `Authenticator` is the idiomatic place for 401 handling, but it is
 * invoked *after* the response body has been handed back, and it cannot see
 * which API the call was for. More importantly, f3tch needs the token applied
 * before [com.f3tch.core.network.RateLimitInterceptor] consumes a rate-limit
 * permit — a request that is going to 401 should not spend one. So the retry
 * is done inline here, exactly once.
 *
 * A single retry, not a loop: if a freshly-refreshed token also gets a 401,
 * the grant is gone and retrying is just noise.
 */
@Singleton
class AuthInterceptor @Inject constructor(
    private val tokens: TokenProvider,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        // Only Google APIs get the token. Sending it anywhere else would leak
        // the credential to an unrelated host.
        if (!original.url.host.endsWith("googleapis.com")) {
            return chain.proceed(original)
        }

        val token = runBlocking { tokens.accessToken() }
            ?: throw NotAuthorizedException("no Google account connected")

        val response = chain.proceed(original.withBearer(token))
        if (response.code != 401) return response

        F3tchLog.i(TAG, "401 from ${original.url.host}; refreshing once")
        response.close()

        // validAccessToken() refreshes only when the token looks expired, and
        // a 401 means the server disagrees with our expiry view, so the cached
        // token has to be invalidated first.
        val refreshed = runBlocking { tokens.forceRefresh() }
            ?: throw NotAuthorizedException("Google account needs reconnecting")

        return chain.proceed(original.withBearer(refreshed))
    }

    private fun Request.withBearer(token: String): Request =
        newBuilder().header("Authorization", "Bearer $token").build()

    private companion object {
        const val TAG = "AuthInterceptor"
    }
}

/**
 * Supplies bearer tokens to the HTTP layer.
 *
 * Declared here rather than in `:core:auth` so that the network module — which
 * `:core:auth` depends on for its own HTTP calls — does not have to depend
 * back on it. `:core:auth` binds the implementation.
 */
interface TokenProvider {
    /** A currently-valid access token, refreshing on expiry. */
    suspend fun accessToken(): String?

    /** Refreshes unconditionally, after the server rejected a token. */
    suspend fun forceRefresh(): String?
}

/**
 * The account is missing or its grant was revoked.
 *
 * An `IOException` subclass so it propagates through OkHttp's call stack
 * normally; distinguished from a transient failure so the sync orchestrator
 * reports `AUTH_REQUIRED` and the UI prompts a reconnect instead of silently
 * retrying forever.
 */
class NotAuthorizedException(message: String) : IOException(message)
