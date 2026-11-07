package com.f3tch.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The single canonical shape written into the index, whatever the source.
 *
 * f3tch uses one AppSearch document type rather than one per source. That is a
 * deliberate trade:
 *
 *  + a single query can span every source with one `SearchSpec`, which is what
 *    makes a unified search bar feel instant;
 *  + adding a source needs no schema migration;
 *  - per-source fields have to be flattened into [keywords] / [extras].
 *
 * Source identity is preserved in two ways: [sourceId] (an indexed, exactly
 * matched property, so queries can filter) and the AppSearch *namespace*
 * (so a source's documents can be dropped wholesale without a query).
 */
data class IndexDocument(
    /** Stable within a namespace. Re-using an id updates the document in place. */
    val id: String,
    val sourceId: SourceId,
    val category: ResultCategory,

    /** Primary display line; most heavily weighted field in ranking. */
    val title: String,
    /** Secondary display line: path, sender, phone number, app name. */
    val subtitle: String? = null,
    /** Full searchable text. Never shown verbatim unless [sensitivity] permits. */
    val body: String? = null,

    /**
     * Extra match terms that should not be displayed: package names, file
     * extensions, initials, camel-case splits, transliterations, nicknames.
     */
    val keywords: List<String> = emptyList(),

    val packageName: String? = null,
    val mimeType: String? = null,

    /** Content timestamp (modified/received/called), epoch millis. 0 = unknown. */
    val timestamp: Long = 0L,
    val sizeBytes: Long = 0L,

    val sensitivity: Sensitivity = Sensitivity.PERSONAL,

    /** How to open this result. */
    val launch: LaunchAction,

    /** Resolvable icon reference; see [IconRef]. */
    val icon: IconRef = IconRef.None,

    /**
     * Document lifetime in millis from write; 0 means "until explicitly
     * removed". Used to make in-app content and web-derived rows self-expiring
     * rather than relying on a sweeper to be correct.
     */
    val ttlMillis: Long = 0L,

    /** Opaque per-source payload, e.g. Drive file id or Gmail thread id. */
    val extras: Map<String, String> = emptyMap(),
)

/** How to obtain a result's icon at render time, without storing bitmaps. */
@Immutable
@Serializable
sealed interface IconRef {
    @Serializable
    @SerialName("None")
    data object None : IconRef

    /** Resolve via `PackageManager.getApplicationIcon`. */
    @Serializable
    @SerialName("AppIcon")
    data class AppIcon(val packageName: String) : IconRef

    /** Resolve via `LauncherApps.getShortcutIconDrawable`. */
    @Serializable
    @SerialName("ShortcutIcon")
    data class ShortcutIcon(val packageName: String, val shortcutId: String) : IconRef

    /** Thumbnail from a content uri (MediaStore / Drive thumbnailLink). */
    @Serializable
    @SerialName("Thumbnail")
    data class Thumbnail(val uri: String) : IconRef

    /** A named vector in the design system, e.g. "file_pdf", "call_missed". */
    @Serializable
    @SerialName("Builtin")
    data class Builtin(val name: String) : IconRef

    /** Monogram fallback (contacts without photos). */
    @Serializable
    @SerialName("Monogram")
    data class Monogram(val text: String) : IconRef
}
