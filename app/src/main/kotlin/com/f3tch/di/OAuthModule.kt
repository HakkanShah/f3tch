package com.f3tch.di

import com.f3tch.BuildConfig
import com.f3tch.core.auth.OAuthClientConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Supplies the OAuth client id from `BuildConfig`.
 *
 * Lives in `:app` because `BuildConfig` is generated per application module;
 * `:core:auth` depends on the [OAuthClientConfig] interface instead, which
 * also lets tests substitute a fake without a build-time constant.
 *
 * The client id is not a secret — f3tch is a public client and uses PKCE — but
 * it is per-developer, so it comes from an untracked `secrets.properties` and
 * is blank in a fresh clone. [OAuthClientConfig.isConfigured] is false then,
 * and the UI says the cloud sources need setting up rather than opening a
 * browser that would immediately error.
 */
@Module
@InstallIn(SingletonComponent::class)
object OAuthModule {

    @Provides
    @Singleton
    fun oAuthClientConfig(): OAuthClientConfig = object : OAuthClientConfig {
        override val clientId: String = BuildConfig.GOOGLE_OAUTH_CLIENT_ID

        /**
         * Google's installed-app flow requires the redirect scheme to be the
         * reversed client id; the path segment is f3tch's own choice and must
         * match nothing else on the device.
         */
        override val redirectUri: String = "${BuildConfig.OAUTH_REDIRECT_SCHEME}:/oauth2redirect"
    }
}
