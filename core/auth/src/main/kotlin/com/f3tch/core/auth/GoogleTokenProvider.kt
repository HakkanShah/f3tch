package com.f3tch.core.auth

import com.f3tch.core.network.TokenProvider
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adapts [GoogleAuthManager] to the network layer's [TokenProvider].
 *
 * Exists so the dependency points one way — `:core:auth` knows about
 * `:core:network`, never the reverse — and so the HTTP stack can be exercised
 * in tests with a fake token source and no AppAuth.
 */
@Singleton
class GoogleTokenProvider @Inject constructor(
    private val authManager: GoogleAuthManager,
) : TokenProvider {
    override suspend fun accessToken(): String? = authManager.validAccessToken()
    override suspend fun forceRefresh(): String? = authManager.forceRefresh()
}
