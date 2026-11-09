package com.f3tch.core.datastore

import com.f3tch.core.model.BatteryProfile
import com.f3tch.core.model.GmailIndexDepth
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.WebSearchEngine

/**
 * Immutable snapshot of every setting.
 *
 * One object rather than many flows: the search path reads several of these
 * per query, and collecting a single value means no coordination between
 * independently-emitting flows (and no transient state where, say, a source is
 * enabled but its allowlist has not arrived yet).
 */
data class F3tchSettings(
    val enabledSources: Set<SourceId>,
    val overlayEnabled: Boolean,
    val bubbleOnRightEdge: Boolean,
    val bubbleVerticalFraction: Float,
    /** Honour real backdrop blur where the platform supports it. */
    val glassEnabled: Boolean,
    /**
     * Set `FLAG_SECURE` on the overlay window.
     *
     * On by default. The panel renders email subjects, file names and in-app
     * text on top of whatever app the user is in, so any screenshot, screen
     * recording or screen share would capture it — a leak that happens
     * entirely outside f3tch and that the user has no way to reason about.
     */
    val hidePanelFromCapture: Boolean,
    val hapticsEnabled: Boolean,
    val webSearchEngine: WebSearchEngine,
    val webFallbackEnabled: Boolean,
    val batteryProfile: BatteryProfile,
    val gmailIndexDepth: GmailIndexDepth,
    val showSnippets: Boolean,
    val inAppIndexingEnabled: Boolean,
    val inAppAllowlist: Set<String>,
    /**
     * Tree URIs from the system folder picker, the only route to documents
     * that MediaStore will not return on Android 13 and up.
     */
    val indexedFolders: Set<String>,
    /**
     * Fetch autocomplete from the chosen web engine as the user types.
     *
     * Off unless the user turns it on, and it is the only thing in f3tch that
     * sends what they are typing anywhere. Everything else is answered from
     * the device, so this is the one switch that changes the app's privacy
     * story rather than its behaviour.
     */
    val webSuggestionsEnabled: Boolean,
    /**
     * Quick-action tiles, in the order they appear.
     *
     * A list rather than a set, because position is the point: the row is
     * meant to be hit from muscle memory, which needs the third tile to stay
     * the third tile. Stored as ids so an action can be renamed or
     * re-iconed without invalidating anyone's choices.
     */
    val quickActions: List<String>,
    val onboardingComplete: Boolean,
    val schemaVersion: Int,
) {
    fun isEnabled(sourceId: SourceId): Boolean = sourceId in enabledSources

    /**
     * In-app indexing requires three separate yeses: the master toggle, at
     * least one allowlisted package, and the source itself being on. Any one
     * of them being off means the accessibility service does no work at all.
     */
    val inAppIndexingActive: Boolean
        get() = inAppIndexingEnabled &&
            inAppAllowlist.isNotEmpty() &&
            isEnabled(SourceId.IN_APP_CONTENT)

    companion object {
        /** Used before the first DataStore emission, so the UI never waits. */
        val Defaults = F3tchSettings(
            enabledSources = setOf(
                SourceId.INSTALLED_APPS,
                SourceId.APP_SHORTCUTS,
                SourceId.SYSTEM_ACTIONS,
            ),
            overlayEnabled = true,
            bubbleOnRightEdge = true,
            bubbleVerticalFraction = 0.62f,
            glassEnabled = true,
            hidePanelFromCapture = true,
            hapticsEnabled = true,
            webSearchEngine = WebSearchEngine.DUCKDUCKGO,
            webFallbackEnabled = true,
            batteryProfile = BatteryProfile.BALANCED,
            gmailIndexDepth = GmailIndexDepth.METADATA_ONLY,
            showSnippets = true,
            inAppIndexingEnabled = false,
            inAppAllowlist = emptySet(),
            indexedFolders = emptySet(),
            webSuggestionsEnabled = false,
            quickActions = emptyList(),
            onboardingComplete = false,
            schemaVersion = 1,
        )
    }
}
