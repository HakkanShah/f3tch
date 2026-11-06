package com.f3tch.feature.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f3tch.core.auth.GoogleAuthManager
import com.f3tch.core.auth.GoogleScopes
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.AppSearchIndex
import com.f3tch.core.model.GmailIndexDepth
import com.f3tch.core.model.SourceId
import com.f3tch.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Google account connection, and the scope choices that depend on it.
 *
 * ### Incremental authorisation
 *
 * The scope set is assembled from which cloud sources the user has actually
 * switched on, and whether they opted into Gmail previews. A user who only
 * wants Drive is never shown a Gmail consent screen. This is the difference
 * between asking for what is needed and asking for everything up front
 * because it is simpler to implement.
 */
@HiltViewModel
class AccountViewModel @Inject constructor(
    private val authManager: GoogleAuthManager,
    private val settings: SettingsRepository,
    private val syncScheduler: SyncScheduler,
    private val index: AppSearchIndex,
) : ViewModel() {

    val uiState: StateFlow<AccountUiState> =
        combine(settings.settings, authManager.credentials) { current, credentials ->
            AccountUiState(
                configured = authManager.isConfigured,
                connectedEmail = credentials?.accountEmail,
                connected = credentials != null,
                grantedScopes = credentials?.grantedScopes ?: emptySet(),
                driveEnabled = current.isEnabled(SourceId.GOOGLE_DRIVE),
                gmailEnabled = current.isEnabled(SourceId.GMAIL),
                gmailDepth = current.gmailIndexDepth,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AccountUiState(
                configured = authManager.isConfigured,
                connectedEmail = null,
                connected = false,
                grantedScopes = emptySet(),
                driveEnabled = false,
                gmailEnabled = false,
                gmailDepth = GmailIndexDepth.METADATA_ONLY,
            ),
        )

    /**
     * The intent that starts consent, or null when no client id is configured.
     *
     * Asks only for what the enabled sources need; see the class doc.
     */
    fun connectIntent(state: AccountUiState): Intent? {
        val scopes = buildSet {
            if (state.driveEnabled) add(GoogleScopes.DRIVE_METADATA)
            if (state.gmailEnabled) {
                add(
                    when (state.gmailDepth) {
                        GmailIndexDepth.METADATA_ONLY -> GoogleScopes.GMAIL_METADATA
                        GmailIndexDepth.WITH_SNIPPETS -> GoogleScopes.GMAIL_READONLY
                    },
                )
            }
        }
        if (scopes.isEmpty()) return null
        return authManager.authorizationIntent(scopes)
    }

    fun onAuthorizationResult(data: Intent?) {
        viewModelScope.launch {
            val credentials = authManager.handleAuthorizationResult(data)
            if (credentials != null) {
                // Index immediately: the user just granted access and expects
                // to be able to search their Drive, not to wait for a window.
                syncScheduler.syncCloudNow(full = true)
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            authManager.disconnect()
            // Revoking access must take the indexed data with it. Leaving
            // Drive filenames searchable after disconnecting would mean the
            // disconnect button did not do what it says.
            runCatching {
                index.clearSource(SourceId.GOOGLE_DRIVE)
                index.clearSource(SourceId.GMAIL)
            }
            settings.setSourceEnabled(SourceId.GOOGLE_DRIVE, false)
            settings.setSourceEnabled(SourceId.GMAIL, false)
        }
    }

    fun setDriveEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.setSourceEnabled(SourceId.GOOGLE_DRIVE, enabled)
            if (!enabled) runCatching { index.clearSource(SourceId.GOOGLE_DRIVE) }
        }
    }

    fun setGmailEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.setSourceEnabled(SourceId.GMAIL, enabled)
            if (!enabled) runCatching { index.clearSource(SourceId.GMAIL) }
        }
    }

    /**
     * Changing depth changes the required scope, so the existing grant is no
     * longer sufficient and the index has to be rebuilt under the new one.
     */
    fun setGmailDepth(depth: GmailIndexDepth) {
        viewModelScope.launch {
            settings.setGmailIndexDepth(depth)
            runCatching { index.clearSource(SourceId.GMAIL) }
        }
    }

    fun syncCloudNow() {
        viewModelScope.launch { syncScheduler.syncCloudNow(full = false) }
    }
}

data class AccountUiState(
    /** False when the build has no OAuth client id; see OAuthModule. */
    val configured: Boolean,
    val connectedEmail: String?,
    val connected: Boolean,
    val grantedScopes: Set<String>,
    val driveEnabled: Boolean,
    val gmailEnabled: Boolean,
    val gmailDepth: GmailIndexDepth,
) {
    val hasDriveGrant: Boolean get() = GoogleScopes.DRIVE_METADATA in grantedScopes
    val hasGmailGrant: Boolean
        get() = GoogleScopes.GMAIL_METADATA in grantedScopes ||
            GoogleScopes.GMAIL_READONLY in grantedScopes

    /** The enabled sources are missing a grant, so consent must be re-run. */
    val needsReconnect: Boolean
        get() = connected &&
            ((driveEnabled && !hasDriveGrant) || (gmailEnabled && !hasGmailGrant))
}
