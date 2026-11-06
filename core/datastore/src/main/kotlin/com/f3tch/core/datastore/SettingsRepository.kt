package com.f3tch.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.f3tch.core.model.BatteryProfile
import com.f3tch.core.model.GmailIndexDepth
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.WebSearchEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Every user-controllable setting, in one place.
 *
 * Preferences DataStore rather than Proto: the set is flat, and the read path
 * matters more than the schema. [settings] is a single `distinctUntilChanged`
 * flow so the overlay can collect once and never re-read individual keys on
 * the search path — a per-keystroke preference lookup is exactly the kind of
 * cost that shows up as jank.
 *
 * Sources are **off by default**, including the non-sensitive ones. f3tch
 * indexes nothing until the user says what to index.
 */
@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {

    val settings: Flow<F3tchSettings> =
        dataStore.data.map(::toSettings).distinctUntilChanged()

    // --- Sources -------------------------------------------------------------

    suspend fun setSourceEnabled(sourceId: SourceId, enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.ENABLED_SOURCES] ?: DEFAULT_ENABLED
            prefs[Keys.ENABLED_SOURCES] =
                if (enabled) current + sourceId.key else current - sourceId.key
        }
    }

    // --- Overlay -------------------------------------------------------------

    suspend fun setOverlayEnabled(enabled: Boolean) = put(Keys.OVERLAY_ENABLED, enabled)

    /**
     * Bubble resting position, stored as a fraction of screen height and a
     * side. Fractions rather than pixels so the bubble lands in the same
     * *visual* place after a rotation, a fold, or a display-size change.
     */
    suspend fun setBubblePosition(onRightEdge: Boolean, verticalFraction: Float) {
        dataStore.edit { prefs ->
            prefs[Keys.BUBBLE_ON_RIGHT] = onRightEdge
            prefs[Keys.BUBBLE_Y_FRACTION] = verticalFraction.coerceIn(0.02f, 0.98f)
        }
    }

    suspend fun setGlassEnabled(enabled: Boolean) = put(Keys.GLASS_ENABLED, enabled)

    suspend fun setHidePanelFromCapture(hide: Boolean) = put(Keys.HIDE_FROM_CAPTURE, hide)
    suspend fun setHapticsEnabled(enabled: Boolean) = put(Keys.HAPTICS_ENABLED, enabled)

    // --- Search --------------------------------------------------------------

    suspend fun setWebSearchEngine(engine: WebSearchEngine) = put(Keys.WEB_ENGINE, engine.key)
    suspend fun setWebFallbackEnabled(enabled: Boolean) = put(Keys.WEB_FALLBACK, enabled)
    suspend fun setBatteryProfile(profile: BatteryProfile) = put(Keys.BATTERY_PROFILE, profile.key)
    suspend fun setGmailIndexDepth(depth: GmailIndexDepth) = put(Keys.GMAIL_DEPTH, depth.key)
    suspend fun setShowSnippets(show: Boolean) = put(Keys.SHOW_SNIPPETS, show)

    // --- In-app (accessibility) indexing ------------------------------------

    suspend fun setInAppIndexingEnabled(enabled: Boolean) = put(Keys.IN_APP_ENABLED, enabled)

    suspend fun setInAppAllowlist(packages: Set<String>) = put(Keys.IN_APP_ALLOWLIST, packages)

    suspend fun addToInAppAllowlist(packageName: String) {
        dataStore.edit { prefs ->
            prefs[Keys.IN_APP_ALLOWLIST] = (prefs[Keys.IN_APP_ALLOWLIST] ?: emptySet()) + packageName
        }
    }

    suspend fun removeFromInAppAllowlist(packageName: String) {
        dataStore.edit { prefs ->
            prefs[Keys.IN_APP_ALLOWLIST] = (prefs[Keys.IN_APP_ALLOWLIST] ?: emptySet()) - packageName
        }
    }

    // --- Onboarding ----------------------------------------------------------

    suspend fun setOnboardingComplete(complete: Boolean) = put(Keys.ONBOARDED, complete)

    /** Wipes every preference. Paired with an index wipe by the caller. */
    suspend fun resetAll() {
        dataStore.edit { it.clear() }
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    private fun toSettings(prefs: Preferences): F3tchSettings {
        val enabled = prefs[Keys.ENABLED_SOURCES] ?: DEFAULT_ENABLED
        return F3tchSettings(
            enabledSources = enabled.mapNotNullTo(LinkedHashSet(), SourceId::fromKey),
            overlayEnabled = prefs[Keys.OVERLAY_ENABLED] ?: true,
            bubbleOnRightEdge = prefs[Keys.BUBBLE_ON_RIGHT] ?: true,
            bubbleVerticalFraction = prefs[Keys.BUBBLE_Y_FRACTION] ?: 0.62f,
            glassEnabled = prefs[Keys.GLASS_ENABLED] ?: true,
            hidePanelFromCapture = prefs[Keys.HIDE_FROM_CAPTURE] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS_ENABLED] ?: true,
            webSearchEngine = WebSearchEngine.fromKey(prefs[Keys.WEB_ENGINE]),
            webFallbackEnabled = prefs[Keys.WEB_FALLBACK] ?: true,
            batteryProfile = BatteryProfile.fromKey(prefs[Keys.BATTERY_PROFILE]),
            gmailIndexDepth = GmailIndexDepth.fromKey(prefs[Keys.GMAIL_DEPTH]),
            showSnippets = prefs[Keys.SHOW_SNIPPETS] ?: true,
            inAppIndexingEnabled = prefs[Keys.IN_APP_ENABLED] ?: false,
            inAppAllowlist = prefs[Keys.IN_APP_ALLOWLIST] ?: emptySet(),
            onboardingComplete = prefs[Keys.ONBOARDED] ?: false,
            schemaVersion = prefs[Keys.SCHEMA_VERSION] ?: 1,
        )
    }

    private object Keys {
        val ENABLED_SOURCES = stringSetPreferencesKey("enabled_sources")
        val OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val BUBBLE_ON_RIGHT = booleanPreferencesKey("bubble_on_right")
        val BUBBLE_Y_FRACTION = floatPreferencesKey("bubble_y_fraction")
        val GLASS_ENABLED = booleanPreferencesKey("glass_enabled")
        val HIDE_FROM_CAPTURE = booleanPreferencesKey("hide_from_capture")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val WEB_ENGINE = stringPreferencesKey("web_engine")
        val WEB_FALLBACK = booleanPreferencesKey("web_fallback")
        val BATTERY_PROFILE = stringPreferencesKey("battery_profile")
        val GMAIL_DEPTH = stringPreferencesKey("gmail_depth")
        val SHOW_SNIPPETS = booleanPreferencesKey("show_snippets")
        val IN_APP_ENABLED = booleanPreferencesKey("in_app_enabled")
        val IN_APP_ALLOWLIST = stringSetPreferencesKey("in_app_allowlist")
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val SCHEMA_VERSION = intPreferencesKey("schema_version")
    }

    private companion object {
        /**
         * Nothing personal is indexed without being asked for. Apps,
         * shortcuts and system actions are the exception: they are public
         * on-device metadata, they are what makes the box useful on first
         * launch, and leaving them off would mean an empty search box with no
         * way to discover that it works.
         */
        val DEFAULT_ENABLED: Set<String> = setOf(
            SourceId.INSTALLED_APPS.key,
            SourceId.APP_SHORTCUTS.key,
            SourceId.SYSTEM_ACTIONS.key,
        )
    }
}
