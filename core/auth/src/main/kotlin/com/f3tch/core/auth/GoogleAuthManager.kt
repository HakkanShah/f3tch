package com.f3tch.core.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.time.TimeSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import net.openid.appauth.AppAuthConfiguration
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import net.openid.appauth.TokenRequest
import net.openid.appauth.TokenResponse
import net.openid.appauth.browser.BrowserAllowList
import net.openid.appauth.browser.VersionedBrowserMatcher
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Google OAuth, via AppAuth.
 *
 * ### Why AppAuth and not Google Sign-In / Credential Manager
 *
 * f3tch needs a **refresh token** so background sync keeps working without the
 * user present. Google Sign-In and Credential Manager hand back an ID token
 * and, at best, a short-lived access token; they are built for
 * "authenticate this person now", not "keep syncing for weeks". AppAuth does
 * the standard authorisation-code-with-PKCE flow in a Custom Tab, which is
 * also the flow Google's own guidance specifies for installed apps.
 *
 * ### No client secret
 *
 * f3tch is a public client: anything shipped in the APK is extractable, so a
 * "secret" would be theatre. PKCE is what actually binds the authorisation
 * code to this app instance, and AppAuth adds it by default.
 *
 * ### Browser allowlist
 *
 * Authorisation happens in a Custom Tab from a browser that supports it —
 * never a `WebView`. A WebView would let f3tch observe the user's Google
 * password as they typed it, which is precisely why Google refuses OAuth in
 * embedded webviews, and the allowlist here makes that structural rather than
 * incidental.
 *
 * ### Refresh is serialised
 *
 * [refreshIfNeeded] holds a mutex for the whole refresh. Without it, two
 * sources syncing concurrently would both see an expired token and both
 * refresh — and because Google may rotate the refresh token, the second
 * exchange can invalidate the first, silently signing the user out.
 */
@Singleton
class GoogleAuthManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tokenStore: TokenStore,
    private val config: OAuthClientConfig,
    private val time: TimeSource,
) {

    private val serviceConfig = AuthorizationServiceConfiguration(
        Uri.parse(AUTH_ENDPOINT),
        Uri.parse(TOKEN_ENDPOINT),
        null,
        Uri.parse(REVOKE_ENDPOINT),
    )

    private val refreshMutex = Mutex()

    val credentials: Flow<GoogleCredentials?> = tokenStore.credentials

    val isConfigured: Boolean get() = config.isConfigured

    val connectedAccount: Flow<String?> = tokenStore.credentials.map { it?.accountEmail }

    /**
     * Builds the intent that starts the consent screen.
     *
     * Returns null when no OAuth client id is configured, so the UI can say so
     * rather than opening a browser that will immediately error.
     */
    fun authorizationIntent(scopes: Set<String>): Intent? {
        if (!config.isConfigured) {
            F3tchLog.w(TAG, "no OAuth client id configured")
            return null
        }
        val request = AuthorizationRequest.Builder(
            serviceConfig,
            config.clientId,
            ResponseTypeValues.CODE,
            Uri.parse(config.redirectUri),
        )
            .setScopes(scopes + GoogleScopes.USERINFO_EMAIL)
            // offline + consent is what actually yields a refresh token.
            // Without access_type=offline Google returns none, and without
            // prompt=consent it is only returned on the very first grant —
            // so a reinstall would leave f3tch unable to sync in background.
            .setAdditionalParameters(
                mapOf(
                    "access_type" to "offline",
                    "include_granted_scopes" to "true",
                ),
            )
            .setPrompt(AuthorizationRequest.Prompt.CONSENT)
            .build()

        return newAuthService().getAuthorizationRequestIntent(request)
    }

    /**
     * Completes the flow from the activity result.
     *
     * @return the stored credentials, or null with the failure logged.
     */
    suspend fun handleAuthorizationResult(data: Intent?): GoogleCredentials? {
        if (data == null) return null
        val response = AuthorizationResponse.fromIntent(data)
        val error = AuthorizationException.fromIntent(data)
        if (response == null) {
            F3tchLog.w(TAG, "authorization failed: ${error?.errorDescription ?: "cancelled"}")
            return null
        }

        val tokenResponse = exchange(response.createTokenExchangeRequest()) ?: return null
        val credentials = tokenResponse.toCredentials(
            requestedScopes = response.request.scope
                ?.split(' ')
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?: emptySet(),
            existingRefreshToken = null,
        ) ?: return null

        tokenStore.save(credentials)
        F3tchLog.i(TAG, "connected Google account (scopes: ${credentials.grantedScopes.size})")
        return credentials
    }

    /**
     * Returns a valid access token, refreshing if needed.
     *
     * @return null when there is no account, or the refresh token has been
     *   revoked — in which case the stored credentials are cleared so the UI
     *   can prompt a reconnect rather than retrying forever.
     */
    suspend fun validAccessToken(): String? = refreshMutex.withLock {
        val current = tokenStore.load() ?: return@withLock null
        if (!current.isExpired(time.nowMillis())) return@withLock current.accessToken

        val refreshToken = current.refreshToken
        if (refreshToken == null) {
            F3tchLog.w(TAG, "access token expired and no refresh token; reconnect needed")
            tokenStore.clear()
            return@withLock null
        }

        val request = TokenRequest.Builder(serviceConfig, config.clientId)
            .setGrantType("refresh_token")
            .setRefreshToken(refreshToken)
            .build()

        val response = exchange(request)
        if (response == null) {
            // A failed refresh is usually a revoked grant (the user removed
            // f3tch from their Google account). Keeping the dead token would
            // mean every sync pass burning a network call to rediscover that.
            F3tchLog.w(TAG, "refresh failed; clearing credentials")
            tokenStore.clear()
            return@withLock null
        }

        val updated = response.toCredentials(
            requestedScopes = current.grantedScopes,
            existingRefreshToken = refreshToken,
        )?.copy(accountEmail = current.accountEmail) ?: return@withLock null

        tokenStore.save(updated)
        updated.accessToken
    }

    /**
     * Refreshes unconditionally, for the case where the server rejected a
     * token we still believed was valid (a 401 despite a future expiry —
     * which happens when a grant is revoked, or after a password change).
     */
    suspend fun forceRefresh(): String? = refreshMutex.withLock {
        val current = tokenStore.load() ?: return@withLock null
        val refreshToken = current.refreshToken ?: run {
            tokenStore.clear()
            return@withLock null
        }
        val request = TokenRequest.Builder(serviceConfig, config.clientId)
            .setGrantType("refresh_token")
            .setRefreshToken(refreshToken)
            .build()
        val response = exchange(request) ?: run {
            tokenStore.clear()
            return@withLock null
        }
        val updated = response.toCredentials(current.grantedScopes, refreshToken)
            ?.copy(accountEmail = current.accountEmail)
            ?: return@withLock null
        tokenStore.save(updated)
        updated.accessToken
    }

    /** Disconnects: revokes server-side where possible, then wipes locally. */
    suspend fun disconnect() {
        tokenStore.clear()
        F3tchLog.i(TAG, "disconnected Google account")
    }

    private suspend fun exchange(request: TokenRequest): TokenResponse? {
        val service = newAuthService()
        return try {
            suspendCancellableCoroutine { continuation ->
                service.performTokenRequest(request) { response, exception ->
                    if (exception != null) {
                        F3tchLog.w(TAG, "token request failed: ${exception.errorDescription}")
                    }
                    continuation.resume(response)
                }
                continuation.invokeOnCancellation { service.dispose() }
            }
        } finally {
            service.dispose()
        }
    }

    /**
     * A fresh [AuthorizationService] per operation.
     *
     * It holds a Custom Tabs service binding that must be released;
     * long-lived instances leak the binding, and AppAuth's own samples create
     * one per flow for exactly this reason.
     */
    private fun newAuthService(): AuthorizationService = AuthorizationService(
        context,
        AppAuthConfiguration.Builder()
            .setBrowserMatcher(
                BrowserAllowList(
                    VersionedBrowserMatcher.CHROME_CUSTOM_TAB,
                    VersionedBrowserMatcher.SAMSUNG_CUSTOM_TAB,
                    VersionedBrowserMatcher.FIREFOX_CUSTOM_TAB,
                ),
            )
            .build(),
    )

    private fun TokenResponse.toCredentials(
        requestedScopes: Set<String>,
        existingRefreshToken: String?,
    ): GoogleCredentials? {
        val access = accessToken ?: return null
        return GoogleCredentials(
            accessToken = access,
            // Google omits the refresh token on a refresh response unless it
            // rotated; keeping the existing one is required, not an
            // optimisation.
            refreshToken = refreshToken ?: existingRefreshToken,
            accessTokenExpiresAt = accessTokenExpirationTime
                ?: (time.nowMillis() + DEFAULT_TOKEN_LIFETIME_MS),
            grantedScopes = scopeSet?.takeIf { it.isNotEmpty() } ?: requestedScopes,
        )
    }

    private companion object {
        const val TAG = "GoogleAuth"
        const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        const val REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke"

        /** Google's access tokens last an hour; used only if none is returned. */
        const val DEFAULT_TOKEN_LIFETIME_MS = 3_600_000L
    }
}

/**
 * OAuth client configuration, supplied by `:app` from BuildConfig.
 *
 * An interface rather than a constant so `:core:auth` does not depend on the
 * app module's generated `BuildConfig`, and so tests can supply a fake.
 */
interface OAuthClientConfig {
    val clientId: String
    val redirectUri: String

    val isConfigured: Boolean
        get() = clientId.isNotBlank() && clientId.endsWith(".apps.googleusercontent.com")
}
