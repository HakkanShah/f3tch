package com.f3tch.sources.actions

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.core.common.text.Fuzzy
import com.f3tch.sources.InstantSource
import com.f3tch.sources.SearchSource
import com.f3tch.sources.apps.TopK
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * System settings screens, as searchable actions.
 *
 * ### Why a curated list rather than scraping Settings
 *
 * Android has no public API to enumerate settings entries, and the private one
 * (`SettingsSearchProvider`) is not accessible to third-party apps. Scraping
 * the Settings app's UI through accessibility would be both fragile and a
 * gross use of that permission.
 *
 * So f3tch ships a curated list of the ~30 `Settings.ACTION_*` intents people
 * actually search for, each with the synonyms they are likely to type — "wifi"
 * for "Wi-Fi", "hotspot" for "tethering", "ringtone" for "sound". Every entry
 * is resolved against the package manager before being indexed, so an action
 * the device does not implement never appears as a dead result.
 *
 * It also includes f3tch's own permission screens, which is the fastest route
 * to the overlay permission when someone is trying to turn it on.
 */
@Singleton
class SystemActionsSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val time: TimeSource,
) : SearchSource, InstantSource {

    override val id: SourceId = SourceId.SYSTEM_ACTIONS

    /** Resolvable actions only; computed once, then held. */
    private val available: List<ActionEntry> by lazy {
        CATALOG.filter { it.isResolvable(context) }
            .map { it.withNormalizedTerms() }
    }

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport {
        val started = time.elapsedNanos()
        writer.clearSource(id)
        val written = writer.write(id, available.map { it.toDocument() })
        return SyncReport(
            sourceId = id,
            scope = SyncScope.FULL,
            documentsWritten = written,
            durationMillis = (time.elapsedNanos() - started) / 1_000_000L,
            outcome = SyncOutcome.SUCCESS,
        )
    }

    override fun instantResults(query: SearchQuery, limit: Int): List<SearchResult> {
        if (query.isBlank) return emptyList()
        if (!query.filters.allows(SourceId.SYSTEM_ACTIONS)) return emptyList()
        val best = TopK<SearchResult>(limit)
        for (entry in available) {
            val score = if (query.tokens.size > 1) {
                Fuzzy.scoreTokens(query.tokens, entry.terms)
            } else {
                Fuzzy.bestScore(query.normalized, entry.terms)
            }
            // Settings are a long tail: a weak fuzzy hit on 30 entries is
            // mostly noise, so the bar is higher than for apps.
            if (score < ACTION_MATCH_FLOOR) continue
            best.offer(score, entry.toResult(score))
        }
        return best.toList()
    }

    private companion object {
        /** Below a word-prefix-grade match, a settings hit is not worth a row. */
        const val ACTION_MATCH_FLOOR = 0.55f

        val CATALOG: List<ActionEntry> = listOf(
            ActionEntry(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi", listOf("wifi", "wlan", "network", "internet"), "settings"),
            ActionEntry(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth", listOf("bt", "pair", "headphones", "earbuds"), "settings"),
            ActionEntry(Settings.ACTION_AIRPLANE_MODE_SETTINGS, "Airplane mode", listOf("flight", "aeroplane", "offline"), "settings"),
            ActionEntry(Settings.ACTION_DATA_ROAMING_SETTINGS, "Mobile network", listOf("cellular", "data", "roaming", "sim"), "settings"),
            ActionEntry(Settings.ACTION_DISPLAY_SETTINGS, "Display", listOf("brightness", "screen", "dark mode", "refresh rate"), "settings"),
            ActionEntry(Settings.ACTION_SOUND_SETTINGS, "Sound & vibration", listOf("volume", "ringtone", "silent", "audio"), "settings"),
            ActionEntry(Settings.ACTION_BATTERY_SAVER_SETTINGS, "Battery saver", listOf("power saving", "low power"), "settings"),
            ActionEntry(Settings.ACTION_APPLICATION_SETTINGS, "Apps", listOf("applications", "installed", "uninstall"), "settings"),
            ActionEntry(Settings.ACTION_LOCATION_SOURCE_SETTINGS, "Location", listOf("gps", "geolocation"), "settings"),
            ActionEntry(Settings.ACTION_PRIVACY_SETTINGS, "Privacy", listOf("permissions", "camera access", "mic access"), "settings"),
            ActionEntry(Settings.ACTION_SECURITY_SETTINGS, "Security", listOf("lock screen", "pin", "password", "fingerprint"), "settings"),
            ActionEntry(Settings.ACTION_DATE_SETTINGS, "Date & time", listOf("clock", "timezone", "24 hour"), "settings"),
            ActionEntry(Settings.ACTION_LOCALE_SETTINGS, "Languages", listOf("language", "locale", "keyboard layout"), "settings"),
            ActionEntry(Settings.ACTION_INPUT_METHOD_SETTINGS, "Keyboard", listOf("input method", "ime", "typing"), "settings"),
            ActionEntry(Settings.ACTION_ACCESSIBILITY_SETTINGS, "Accessibility", listOf("talkback", "a11y", "magnification"), "settings"),
            ActionEntry(Settings.ACTION_NFC_SETTINGS, "NFC", listOf("contactless", "tap to pay"), "settings"),
            ActionEntry(Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "Storage", listOf("disk", "space", "free up"), "settings"),
            ActionEntry(Settings.ACTION_CAST_SETTINGS, "Cast", listOf("screen mirroring", "chromecast"), "settings"),
            ActionEntry(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, "Notification access", listOf("notifications"), "settings"),
            ActionEntry(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, "Default apps", listOf("browser", "default", "open with"), "settings"),
            ActionEntry(Settings.ACTION_DEVICE_INFO_SETTINGS, "About phone", listOf("android version", "build number", "device"), "settings"),
            ActionEntry(Settings.ACTION_USAGE_ACCESS_SETTINGS, "Usage access", listOf("app usage"), "settings"),
            ActionEntry(Settings.ACTION_VPN_SETTINGS, "VPN", listOf("vpn"), "settings"),
            ActionEntry(Settings.ACTION_PRINT_SETTINGS, "Printing", listOf("printer", "print"), "settings"),
            ActionEntry(Settings.ACTION_DREAM_SETTINGS, "Screen saver", listOf("daydream", "always on"), "settings"),
            ActionEntry(Settings.ACTION_HOME_SETTINGS, "Default home app", listOf("launcher", "home screen"), "settings"),
            ActionEntry(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "Display over other apps", listOf("overlay", "draw over", "f3tch bubble"), "settings"),
            ActionEntry(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, "Battery optimisation", listOf("doze", "background restriction"), "settings"),
            ActionEntry(Settings.ACTION_APP_NOTIFICATION_SETTINGS, "Notification settings", listOf("notification", "alerts"), "settings"),
            ActionEntry(Settings.ACTION_SYNC_SETTINGS, "Accounts & sync", listOf("google account", "sync"), "settings"),
        )
    }
}

/** One searchable system action. */
data class ActionEntry(
    val action: String,
    val label: String,
    val synonyms: List<String>,
    val iconName: String,
    val terms: List<String> = emptyList(),
) {
    fun withNormalizedTerms(): ActionEntry =
        copy(terms = TextNormalizer.indexTerms(label, synonyms + listOf("settings")))

    /**
     * Only index actions the device will actually honour.
     *
     * `Settings.ACTION_*` constants are just strings; whether anything resolves
     * them varies by OEM, by Android version and by form factor. Indexing an
     * unresolvable one gives a result that does nothing when tapped, which is
     * worse than no result.
     */
    fun isResolvable(context: Context): Boolean {
        val intent = Intent(action)
        return runCatching {
            context.packageManager.resolveActivity(intent, 0) != null
        }.getOrDefault(false)
    }

    fun toDocument(): IndexDocument = IndexDocument(
        id = action,
        sourceId = SourceId.SYSTEM_ACTIONS,
        category = ResultCategory.ACTIONS,
        title = label,
        subtitle = "Settings",
        keywords = terms,
        sensitivity = Sensitivity.PUBLIC,
        launch = LaunchAction.SystemAction(action),
        icon = IconRef.Builtin(iconName),
    )

    fun toResult(score: Float): SearchResult = SearchResult(
        id = action,
        sourceId = SourceId.SYSTEM_ACTIONS,
        category = ResultCategory.ACTIONS,
        title = label,
        subtitle = "Settings",
        icon = IconRef.Builtin(iconName),
        launch = LaunchAction.SystemAction(action),
        sensitivity = Sensitivity.PUBLIC,
        score = score,
        phase = SearchPhase.INSTANT,
    )
}
