package com.f3tch.core.auth.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.f3tch.core.auth.GoogleAuthManager
import com.f3tch.core.auth.GoogleTokenProvider
import com.f3tch.core.auth.KeystoreCipher
import com.f3tch.core.auth.TokenStore
import com.f3tch.core.network.TokenProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface AuthBindings {
    @Binds
    fun tokenProvider(impl: GoogleTokenProvider): TokenProvider
}

@Module
@InstallIn(SingletonComponent::class)
object AuthModule {

    /**
     * Credentials go in their own DataStore file, not the settings one.
     *
     * Two reasons: a corrupt settings file must not take the account with it
     * (and vice versa), and "delete my account" should be a file-level
     * operation rather than a key removal that leaves the value recoverable in
     * the preferences file's unused pages.
     */
    @Provides
    @Singleton
    fun tokenStore(
        dataStore: DataStore<Preferences>,
        cipher: KeystoreCipher,
        json: Json,
    ): TokenStore = TokenStore(dataStore, cipher, json)
}
