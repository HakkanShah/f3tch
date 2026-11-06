package com.f3tch.core.auth

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.f3tch.core.common.log.F3tchLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OAuth credentials at rest.
 *
 * The whole blob is encrypted by [KeystoreCipher] before it reaches DataStore,
 * so the preferences file on disk contains one opaque base64 string. That is
 * stronger than encrypting individual fields: it hides the token *lengths* and
 * the granted scopes too, and it means adding a field later needs no migration.
 */
@Singleton
class TokenStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val cipher: KeystoreCipher,
    private val json: Json,
) {

    val credentials: Flow<GoogleCredentials?> =
        dataStore.data.map { prefs -> prefs[KEY]?.let(::decode) }

    suspend fun load(): GoogleCredentials? = credentials.first()

    suspend fun save(credentials: GoogleCredentials) {
        val encrypted = cipher.encrypt(json.encodeToString(credentials))
        if (encrypted == null) {
            // Refusing to store plaintext is the only safe failure here.
            F3tchLog.e(TAG, "refusing to persist credentials: encryption unavailable")
            return
        }
        dataStore.edit { it[KEY] = encrypted }
    }

    /**
     * Forgets the account.
     *
     * Deletes the keystore key as well as the ciphertext: if a copy of the
     * preferences file was taken while the account was connected, destroying
     * the key is what makes that copy useless.
     */
    suspend fun clear() {
        dataStore.edit { it.remove(KEY) }
        cipher.deleteKey()
    }

    private fun decode(encoded: String): GoogleCredentials? {
        val plaintext = cipher.decrypt(encoded) ?: return null
        return runCatching { json.decodeFromString<GoogleCredentials>(plaintext) }
            .onFailure { F3tchLog.w(TAG, "stored credentials unreadable", it) }
            .getOrNull()
    }

    private companion object {
        const val TAG = "TokenStore"
        val KEY = stringPreferencesKey("google_credentials_v1")
    }
}

/**
 * What f3tch holds after a successful authorisation.
 *
 * [grantedScopes] is stored because incremental authorisation means the set
 * can grow: a user who connected Drive and later adds Gmail must not have
 * their Drive grant silently replaced, and the sources need to know what they
 * are actually allowed to call before calling it.
 */
@Serializable
data class GoogleCredentials(
    val accessToken: String,
    val refreshToken: String?,
    /** Epoch millis. */
    val accessTokenExpiresAt: Long,
    val grantedScopes: Set<String>,
    val accountEmail: String? = null,
) {
    fun isExpired(nowMillis: Long, skewMillis: Long = DEFAULT_SKEW): Boolean =
        nowMillis >= accessTokenExpiresAt - skewMillis

    fun hasScope(scope: String): Boolean = scope in grantedScopes

    companion object {
        /**
         * Treat a token as expired a minute early. A token that expires
         * mid-request produces a confusing 401 partway through a sync; one
         * minute of margin covers clock skew and request latency.
         */
        const val DEFAULT_SKEW = 60_000L
    }
}

/** The OAuth scopes f3tch can ask for, each tied to one capability. */
object GoogleScopes {
    /**
     * Drive **metadata only**: names, types, modified times, parents. Not file
     * contents. Searching finds the file; opening it happens in Drive, which
     * already has the user's session.
     */
    const val DRIVE_METADATA = "https://www.googleapis.com/auth/drive.metadata.readonly"

    /**
     * Gmail **metadata only**: headers and labels, with message bodies
     * withheld *by Google*, not merely ignored by f3tch. This is the default
     * and the reason the default is defensible.
     */
    const val GMAIL_METADATA = "https://www.googleapis.com/auth/gmail.metadata"

    /**
     * Gmail read access, needed only to index the server-side snippet. Strictly
     * more exposure for strictly more utility; requested only if the user opts
     * into snippet indexing.
     */
    const val GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly"

    /** Identifies which account was connected, for display. */
    const val USERINFO_EMAIL = "https://www.googleapis.com/auth/userinfo.email"
}
