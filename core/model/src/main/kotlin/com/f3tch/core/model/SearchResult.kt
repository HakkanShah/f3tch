package com.f3tch.core.model

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * A ranked, display-ready result.
 *
 * Deliberately immutable and free of framework types so the whole result list
 * is a stable Compose input — the overlay re-renders on every keystroke and
 * cannot afford unstable parameters forcing recomposition of every row.
 */
@Immutable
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
    /**
     * Why this is on screen, for rows the user did not ask for: "opened 3×
     * today", "2h ago". Only the zero state sets it. A suggestion that cannot
     * say why it is being suggested is clutter, and the honest ones are also
     * the ones a user can learn to predict.
     */
    val reason: String? = null,
    /**
     * Secondary actions, e.g. "Call", "Copy number".
     *
     * `ImmutableList`, not `List`: Compose treats `List` as unstable because
     * the runtime cannot prove the instance is not an `ArrayList` someone
     * still holds a reference to. That downgrades every row's skipping to
     * instance equality — and this list is re-derived on every keystroke, so
     * instance equality always fails. The immutable type makes stability
     * provable rather than promised.
     */
    val secondaryActions: ImmutableList<SecondaryAction> = persistentListOf(),
    /** Which search phase produced this row; used for latency telemetry. */
    val phase: SearchPhase = SearchPhase.LOCAL_INDEX,
) {
    /** Identity for de-duplication across sources (same file in Drive + on disk). */
    val dedupeKey: String
        get() {
            // A file reached two ways is still one file. MediaStore hands out
            // content://media/... and the Storage Access Framework hands out
            // content://com.android.externalstorage.documents/..., so the same
            // audio file indexed by both sources produced two identical rows
            // one above the other. Nothing in either URI reveals that they
            // are the same object, so identity falls back to what the user
            // can see: the name, plus the modification time to second
            // granularity, which separates two genuinely different files that
            // happen to share a name.
            if (category == ResultCategory.FILES) {
                return "file:${title.lowercase()}:${timestamp / 1000L}"
            }
            return launchKey
        }

    private val launchKey: String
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

@Immutable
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
