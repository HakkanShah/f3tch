package com.f3tch.sources.accessibility

import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.sources.SearchSource
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.absoluteValue

/**
 * In-app content, as read by the accessibility service.
 *
 * ### This source is push, not pull
 *
 * Every other source enumerates something on demand. This one cannot: there
 * is no API to ask "what text is in WhatsApp". Content only becomes visible
 * when the user is looking at it, so [F3tchAccessibilityService] pushes
 * documents in as screens are seen, and [sync] exists only to satisfy the
 * [SearchSource] contract and to let the orchestrator clear the namespace when
 * the feature is switched off.
 *
 * ### Document identity
 *
 * Keyed on a hash of the package plus the screen's text, so re-seeing the same
 * screen updates one document rather than accumulating duplicates every time
 * the user opens the same conversation. That is also why no counter or
 * timestamp is in the id — including one would defeat it.
 *
 * ### Everything here expires
 *
 * Documents carry a TTL from the user's battery profile (24–72 hours). An
 * index of other apps' screen contents is not something to keep indefinitely,
 * and a TTL means the retention promise is enforced by AppSearch rather than
 * by a sweeper being correct.
 */
@Singleton
class InAppContentSource @Inject constructor(
    private val time: TimeSource,
) : SearchSource {

    override val id: SourceId = SourceId.IN_APP_CONTENT

    /**
     * No runtime permission. The accessibility permission is granted through
     * Settings, not `requestPermissions`, so the generic permission gate does
     * not apply — [F3tchAccessibilityService] simply never runs until the user
     * enables it.
     */
    override val requiredPermissions: List<String> = emptyList()

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport = SyncReport.skipped(
        id,
        "In-app content is captured as you browse, not on a schedule",
    )

    /**
     * Builds a document for one observed screen.
     *
     * @param lines already redacted and scrubbed by [ContentRedactor].
     * @param ttlMillis retention, from the battery profile.
     */
    fun buildDocument(
        packageName: String,
        appLabel: String?,
        windowTitle: String?,
        lines: List<String>,
        ttlMillis: Long,
    ): IndexDocument? {
        if (lines.isEmpty()) return null

        // The first substantial line is the best available title; a window
        // title is usually the app name, which is not distinguishing.
        val title = windowTitle?.takeIf { it.length in 4..80 }
            ?: lines.firstOrNull { it.length in 8..90 }
            ?: lines.first().take(90)

        val body = lines.joinToString(separator = "\n").take(MAX_BODY_CHARS)

        return IndexDocument(
            id = documentId(packageName, body),
            sourceId = SourceId.IN_APP_CONTENT,
            category = ResultCategory.IN_APP,
            title = title,
            subtitle = appLabel ?: packageName,
            body = body,
            keywords = TextNormalizer.indexTerms(title, listOfNotNull(appLabel)),
            packageName = packageName,
            timestamp = time.nowMillis(),
            // Other apps' content is the most sensitive thing f3tch holds, so
            // snippets are suppressed in the overlay (which can be visible
            // over another app, and in screenshots).
            sensitivity = Sensitivity.CONFIDENTIAL,
            launch = LaunchAction.ReopenInApp(
                packageName = packageName,
                // The accessibility capture sees text, never an id or a
                // URI, so there is nothing to deep link with. The launcher
                // uses this to put the app on its own search for the row,
                // which lands beside the real item; it falls back to the
                // clipboard only for apps that offer no search at all.
                clipboardHint = title,
            ),
            icon = IconRef.AppIcon(packageName),
            ttlMillis = ttlMillis,
        )
    }

    /**
     * Stable id for a screen's content.
     *
     * A content hash rather than a counter: the same screen seen twice must
     * produce the same id so the second sighting is an upsert. 64 bits of
     * hash is ample — a collision would merge two screens in one app, which is
     * a cosmetic fault, not a correctness one.
     */
    private fun documentId(packageName: String, body: String): String {
        var hash = 1125899906842597L // FNV-ish seed
        for (c in body) hash = 31 * hash + c.code
        return "$packageName:${hash.absoluteValue.toString(36)}"
    }

    private companion object {
        const val MAX_BODY_CHARS = 4_000
    }
}
