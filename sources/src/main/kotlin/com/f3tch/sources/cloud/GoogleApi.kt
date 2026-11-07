package com.f3tch.sources.cloud

import com.f3tch.core.common.log.F3tchLog
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import com.f3tch.core.network.di.NetworkJson
import dagger.Lazy
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Minimal typed wrapper over the two Google REST endpoints f3tch uses.
 *
 * ### Why no generated client
 *
 * The official `google-api-services-*` libraries pull in the whole
 * `google-api-client` stack — an HTTP layer, a JSON layer and a credential
 * layer that duplicate OkHttp, kotlinx.serialization and f3tch's own token
 * handling. They add several megabytes to the APK and, more importantly, they
 * bypass the interceptor chain where f3tch's rate limiting, quota accounting
 * and auth retry live. Two endpoints and six response shapes are not worth
 * giving that up.
 *
 * ### `fields` on every request
 *
 * Every call sets a partial-response `fields` mask. This is the single highest
 * leverage thing a Google API client can do: it cuts response size by roughly
 * an order of magnitude, which on a 10,000-file Drive is the difference
 * between a few hundred kilobytes and several megabytes of mobile data per
 * full sync.
 */
@Singleton
class GoogleApi @Inject constructor(
    /**
     * `dagger.Lazy`, not `OkHttpClient`, and this is a startup fix rather
     * than a style choice.
     *
     * `SourceRegistry` has to hold instances of every source (it groups them
     * by id and by capability interface), so Dagger constructs the whole
     * multibound set as soon as anything asks for the registry — which the
     * search pipeline does on first composition. With an eager
     * `OkHttpClient` parameter that meant **opening the app** built an HTTP
     * client, its interceptor chain, the OAuth manager, the token store and
     * an Android Keystore handle, plus an OkHttp disk `Cache` pointing at a
     * directory. None of that is needed until a cloud sync actually runs.
     *
     * Deferring it here moves the entire network and auth graph off the
     * startup path without complicating the registry.
     */
    private val client: Lazy<OkHttpClient>,
    /**
     * `@PublishedApi` because [get] is a reified inline function and therefore
     * compiled into the caller, which needs access to the codec. The
     * alternative is threading a `KSerializer` through every call site for no
     * benefit.
     */
    @NetworkJson @property:PublishedApi internal val json: Json,
) {

    /** GETs [url] and decodes it, or null on a non-2xx / parse failure. */
    suspend inline fun <reified T> get(url: HttpUrl): T? = getRaw(url)?.let { body ->
        runCatching { json.decodeFromString<T>(body) }
            .onFailure { F3tchLog.w(TAG, "could not parse ${url.encodedPath}", it) }
            .getOrNull()
    }

    /**
     * Returns the response body, or null for a handled failure.
     *
     * Throws for the failures callers must distinguish: no account, rate
     * limited, or a network error worth retrying. A 404 on a delta cursor is
     * returned as null because it means "start over", not "something broke".
     */
    suspend fun getRaw(url: HttpUrl): String? {
        val request = Request.Builder().url(url).get().build()
        client.get().newCall(request).execute().use { response ->
            return when {
                response.isSuccessful -> response.body?.string()

                // Gmail returns 404 for a historyId that has aged out, Drive
                // for a stale changes page token. Both mean the same thing:
                // the cursor is dead and the next pass must be a full rebuild.
                response.code == 404 || response.code == 410 -> {
                    F3tchLog.i(TAG, "cursor rejected (${response.code}) for ${url.encodedPath}")
                    throw CursorExpiredException(url.encodedPath)
                }

                response.code == 401 || response.code == 403 -> {
                    val body = runCatching { response.body?.string() }.getOrNull()
                    F3tchLog.w(TAG, "not authorised for ${url.encodedPath}: ${body?.take(200)}")
                    throw IOException("not authorised (${response.code})")
                }

                else -> {
                    F3tchLog.w(TAG, "${response.code} from ${url.encodedPath}")
                    throw IOException("HTTP ${response.code}")
                }
            }
        }
    }

    companion object {
        const val TAG = "GoogleApi"

        val DRIVE_BASE: HttpUrl = HttpUrl.Builder()
            .scheme("https").host("www.googleapis.com").addPathSegments("drive/v3").build()

        val GMAIL_BASE: HttpUrl = HttpUrl.Builder()
            .scheme("https").host("gmail.googleapis.com").addPathSegments("gmail/v1").build()
    }
}

/** The stored delta cursor is no longer valid; a full resync is required. */
class CursorExpiredException(val endpoint: String) : IOException("cursor expired for $endpoint")
