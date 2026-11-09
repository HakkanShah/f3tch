package com.f3tch.sources

import com.f3tch.core.model.SourceId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The set of sources that exist, indexed by id.
 *
 * A single injected registry rather than each caller assembling its own list:
 * the sync scheduler, the settings screen and the search pipeline all need to
 * enumerate sources, and they must agree. Adding a source means adding it to
 * the DI module and nothing else.
 */
@Singleton
class SourceRegistry @Inject constructor(
    private val sources: Set<@JvmSuppressWildcards SearchSource>,
) {
    private val byId: Map<SourceId, SearchSource> = sources.associateBy { it.id }

    val all: List<SearchSource> get() = sources.sortedBy { it.id.ordinal }

    operator fun get(sourceId: SourceId): SearchSource? = byId[sourceId]

    /** Sources answerable from memory, in the order they should be consulted. */
    val instant: List<InstantSource> =
        sources.filterIsInstance<InstantSource>()
            .sortedBy { (it as SearchSource).id.ordinal }

    /** Sources queried live rather than indexed. */
    val live: List<LiveSource> = sources.filterIsInstance<LiveSource>()

    /** Sources that write into the index. */
    val indexable: List<SearchSource> =
        // Neither web source writes anything: the fallback row is built
        // locally and suggestions are fetched per keystroke and never stored.
        all.filter { it.id != SourceId.WEB && it.id != SourceId.WEB_SUGGEST }

    fun requiredPermissions(sourceId: SourceId): List<String> =
        byId[sourceId]?.requiredPermissions ?: emptyList()
}
