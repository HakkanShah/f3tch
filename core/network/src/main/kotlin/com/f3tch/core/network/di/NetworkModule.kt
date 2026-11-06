package com.f3tch.core.network.di

import android.content.Context
import com.f3tch.core.network.AuthInterceptor
import com.f3tch.core.network.QuotaInterceptor
import com.f3tch.core.network.RateLimitInterceptor
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /**
     * The one HTTP client.
     *
     * **Interceptor order matters and is the point of this function.** The
     * chain runs top-down on the way out:
     *
     *  1. [AuthInterceptor] first, so a request that cannot be authorised
     *     fails before it spends a rate-limit permit or a quota unit.
     *  2. [QuotaInterceptor] next — the daily budget is the hard ceiling and
     *     should reject before we bother waiting on a token bucket.
     *  3. [RateLimitInterceptor] last, because it *suspends*; putting it
     *     earlier would mean waiting for a permit for a request that the
     *     quota check was about to reject anyway.
     *
     * `retryOnConnectionFailure` is left on (OkHttp's own route retry, not an
     * application-level retry loop), but no application retry interceptor is
     * installed: retries are the sync orchestrator's job, where they can be
     * persisted across process death and respect the server's `Retry-After`.
     */
    @Provides
    @Singleton
    fun okHttpClient(
        @ApplicationContext context: Context,
        authInterceptor: AuthInterceptor,
        quotaInterceptor: QuotaInterceptor,
        rateLimitInterceptor: RateLimitInterceptor,
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .addInterceptor(quotaInterceptor)
        .addInterceptor(rateLimitInterceptor)
        // A small disk cache: Drive and Gmail list responses are revalidated
        // with ETags, so a 304 costs no quota-relevant work and no parsing.
        .cache(Cache(File(context.cacheDir, "http"), CACHE_BYTES))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        // Background sync must not hold a connection open indefinitely waiting
        // on a stalled network; the whole pass has a WorkManager time budget.
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Provides
    @Singleton
    @NetworkJson
    fun networkJson(): Json = Json {
        // Google's APIs add fields without notice; a strict parser would make
        // every such addition a crash.
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
        coerceInputValues = true
    }

    private const val CACHE_BYTES = 4L * 1024 * 1024
}

@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class NetworkJson
