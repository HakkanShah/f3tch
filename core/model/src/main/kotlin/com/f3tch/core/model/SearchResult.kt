package com.f3tch.core.model

/**
 * A ranked, display-ready result.
 *
 * Deliberately immutable and free of framework types so the whole result list
 * is a stable Compose input — the overlay re-renders on every keystroke and
 * cannot afford unstable parameters forcing recomposition of every row.
 */
data class SearchResult(
    val id: String,
    val sourceId: SourceId,
    val category: ResultCategory,
    val title: String,
    val subtitle: String? = null,
    /** Short highlight of the matched text, already redacted if required. */
    val snippet: String? = null,
    val icon: IconRef = IconRef.None,
    val launch: LaunchAction,
    val timestamp: Long = 0L,
    val sensitivity: Sensitivity = Sensitivity.PERSONAL,
    /** Final blended score; higher sorts first. */
    val score: Float = 0f,
    /** Secondary actions, e.g. "Call", "Copy number", "Open containing folder". */
    val secondaryActions: List<SecondaryAction> = emptyList(),
    /** Which search phase produced this row; used for latency telemetry. */
    val phase: SearchPhase = SearchPhase.LOCAL_INDEX,
) {
    /** Identity for de-duplication across sources (same file in Drive + on disk). */
    val dedupeKey: String
        get() = when (val l = launch) {
            is LaunchAction.LaunchApp -> "app:${l.packageName}"
            is LaunchAction.LaunchShortcut -> "shortcut:${l.packageName}/${l.shortcutId}"
            is LaunchAction.ViewUri -> "uri:${l.uri}"
            is LaunchAction.ViewContact -> "contact:${l.lookupUri}"
            is LaunchAction.Dial -> "tel:${l.number}"
            is LaunchAction.OpenUrl -> "url:${l.url}"
            is LaunchAction.SystemAction -> "action:${l.action}"
            is LaunchAction.WebSearch -> "web:${l.query}"
            is LaunchAction.ReopenInApp -> "inapp:${l.packageName}:$title"
            is LaunchAction.CopyText -> "copy:${l.text}"
        }
}

data class SecondaryAction(
    val id: String,
    val label: String,
    val iconName: String,
    val launch: LaunchAction,
)

/**
 * Which stage of the staged search a row came from.
 *
 * f3tch answers in three waves so the first frame after a keystroke is never
 * blocked on I/O: an in-memory pass, then the on-device index, then anything
 * requiring network.
 */
enum class SearchPhase {
    /** Served from RAM; must complete inside one frame. */
    INSTANT,

    /** AppSearch query against local storage. */
    LOCAL_INDEX,

    /** Network-backed live query. */
    REMOTE,

    /** Terminal "search the web for …" affordance. */
    FALLBACK,
}
