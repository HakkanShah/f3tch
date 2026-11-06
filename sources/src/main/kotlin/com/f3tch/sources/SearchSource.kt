package com.f3tch.sources

import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import kotlinx.coroutines.flow.Flow

/**
 * A place f3tch can get results from.
 *
 * Sources come in three flavours, expressed as three interfaces rather than
 * one fat one, because the search pipeline treats them genuinely differently:
 *
 *  * [SearchSource] — indexable. Synced in the background into AppSearch, then
 *    queried through the index like everything else. This is the default and
 *    the only one that scales to tens of thousands of items.
 *  * [InstantSource] — additionally answerable from RAM with no I/O at all.
 *    Only installed apps and system actions qualify (a few hundred items,
 *    already resident), and they are the ones that have to appear within the
 *    first frame after a keystroke.
 *  * [LiveSource] — not indexed at all, queried per keystroke. Only the web
 *    fallback, which has nothing to index.
 *
 * A source may implement more than one.
 */
interface SearchSource {
    val id: SourceId

    /**
     * Runtime permissions this source needs before [sync] can do anything.
     * Checked by the caller; [sync] may also assume nothing and re-check.
     */
    val requiredPermissions: List<String> get() = emptyList()

    /**
     * Brings the index up to date.
     *
     * @param cursor the value this source returned in [SyncReport.cursor] last
     *   time, or null if there is none. Opaque to everything but this source.
     * @param writer scoped so a source can only touch its own namespace.
     */
    suspend fun sync(scope: SyncScope, cursor: String?, writer: IndexWriter): SyncReport
}

/**
 * A source that can answer from memory inside one frame.
 *
 * Implementations must not touch disk, the network, a ContentResolver or a
 * `Binder` — this runs on the search path before the first frame is drawn.
 */
interface InstantSource {
    fun instantResults(query: SearchQuery, limit: Int): List<SearchResult>

    /** Suggestions for the empty query, e.g. most-used apps. */
    fun zeroStateResults(limit: Int): List<SearchResult> = emptyList()
}

/** A source queried live per keystroke rather than indexed. */
interface LiveSource {
    fun liveResults(query: SearchQuery): Flow<List<SearchResult>>
}
