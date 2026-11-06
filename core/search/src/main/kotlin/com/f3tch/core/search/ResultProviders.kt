package com.f3tch.core.search

import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.database.dao.InteractionDao
import com.f3tch.core.datastore.F3tchSettings
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.AppSearchIndex
import com.f3tch.core.index.QueryEngine
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.SourceId
import com.f3tch.sources.LiveSource
import com.f3tch.sources.SearchSource
import com.f3tch.sources.SourceRegistry
import com.f3tch.sources.web.WebSearchSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Wave 1 of the pipeline: results available without any I/O.
 *
 * Every method here is synchronous and must stay that way. It is called on the
 * search dispatcher during the same frame as the keystroke, so a single
 * `suspend` call — even one that usually completes immediately — would move
 * first paint to the next frame and defeat the point.
 */
@Singleton
class InstantResultProvider @Inject constructor(
    private val registry: SourceRegistry,
) {

    fun results(query: SearchQuery, enabled: Set<SourceId>): List<SearchResult> {
        if (query.isBlank) return emptyList()
        val out = ArrayList<SearchResult>(INSTANT_LIMIT * 2)
        for (source in registry.instant) {
            val sourceId = (source as? SearchSource)?.id ?: continue
            if (sourceId !in enabled) continue
            out += source.instantResults(query, INSTANT_LIMIT)
        }
        return out
    }

    fun zeroState(enabled: Set<SourceId>, limit: Int): List<SearchResult> {
        val out = ArrayList<SearchResult>(limit)
        for (source in registry.instant) {
            val sourceId = (source as? SearchSource)?.id ?: continue
            if (sourceId !in enabled) continue
            out += source.zeroStateResults(limit)
            if (out.size >= limit) break
        }
        return out.take(limit)
    }

    private companion object {
        /**
         * Per source, not total. Small because these rows are only a head
         * start — the index pass will supply the full, properly ranked set a
         * few tens of milliseconds later, and asking the instant matcher for
         * more just costs frame time for rows that are about to be replaced.
         */
        const val INSTANT_LIMIT = 6
    }
}

/**
 * Wave 3: sources that are queried rather than indexed.
 *
 * Right now that is only the web fallback (which makes no network call — see
 * [WebSearchSource]). Drive and Gmail are *indexed* rather than live, on
 * purpose: querying them per keystroke would be both slow and a fast route to
 * exhausting the API quota, and their contents change slowly enough that a
 * delta-synced index is fresher than it sounds.
 */
@Singleton
class LiveResultProvider @Inject constructor(
    private val registry: SourceRegistry,
    private val webSearchSource: WebSearchSource,
) {

    /** True when any enabled source needs a network round trip to answer. */
    fun hasNetworkSources(enabled: Set<SourceId>): Boolean =
        registry.live.any { live ->
            val id = (live as? SearchSource)?.id
            id != null && id != SourceId.WEB && id in enabled
        }

    suspend fun results(query: SearchQuery, settings: F3tchSettings): List<SearchResult> {
        val out = ArrayList<SearchResult>(8)
        for (live in registry.live) {
            val id = (live as? SearchSource)?.id ?: continue
            // The web row already shipped with wave 1.
            if (id == SourceId.WEB) continue
            if (id !in settings.enabledSources) continue
            if (!query.filters.allows(id)) continue
            out += runCatching { live.firstPage(query) }
                .onFailure { F3tchLog.w(TAG, "live source ${id.key} failed", it) }
                .getOrDefault(emptyList())
        }
        return out
    }

    /** The terminal "search the web" affordance, emitted in wave 1. */
    fun webRow(query: SearchQuery, settings: F3tchSettings): List<SearchResult> {
        if (query.isBlank) return emptyList()
        if (!query.filters.allows(SourceId.WEB)) return emptyList()
        return listOf(
            webSearchSource.row(
                query = query,
                engineName = settings.webSearchEngine.displayName,
                url = settings.webSearchEngine.urlFor(query.raw),
            ),
        )
    }

    private companion object {
        const val TAG = "LiveResults"
    }
}

/** Takes the first emission of a [LiveSource]'s flow, or nothing. */
private suspend fun LiveSource.firstPage(query: SearchQuery): List<SearchResult> =
    liveResults(query).firstOrNull() ?: emptyList()

/**
 * What the panel shows before anything is typed.
 *
 * This matters more than it sounds: the overlay is opened far more often than
 * it is typed into, so the zero state is the most-seen screen in the app. It
 * is built from the user's own interaction history (what they actually reach
 * for), falling back to the alphabetical app list on a fresh install so it is
 * never blank.
 */
@Singleton
class ZeroStateProvider @Inject constructor(
    private val instantProvider: InstantResultProvider,
    private val settings: SettingsRepository,
    private val interactionDao: InteractionDao,
    private val index: AppSearchIndex,
    private val queryEngine: QueryEngine,
    private val merger: ResultMerger,
    private val time: TimeSource,
) {

    suspend fun load(): SearchResults {
        val current = settings.settings.first()

        // Frecency-ranked recents come from Room, which knows what was opened;
        // the index then supplies the displayable row for each.
        val recentKeys = runCatching {
            interactionDao.topByFrecency(time.nowMillis(), RECENT_LIMIT)
        }.getOrDefault(emptyList())

        val fromIndex = runCatching {
            index.query(
                queryExpression = "",
                spec = queryEngine.buildZeroStateSpec(),
                limit = QueryEngine.ZERO_STATE_PAGE_SIZE,
            )
        }.onFailure { F3tchLog.w(TAG, "zero-state index query failed", it) }
            .getOrDefault(emptyList())

        val boost = recentKeys.associate {
            it.resultKey to (it.openCount.toFloat() to it.lastOpenedAtMillis)
        }

        val indexed = fromIndex.mapNotNull { candidate ->
            val doc = candidate.document
            if (doc.sourceId !in current.enabledSources) return@mapNotNull null
            val key = UnifiedSearch.interactionKey(doc.sourceId, doc.id)
            val opens = boost[key]?.first ?: 0f
            doc.toResult(
                // Recency of use dominates the zero state; relevance has no
                // meaning without a query.
                score = 0.1f + opens,
                snippet = null,
                phase = SearchPhase.LOCAL_INDEX,
            )
        }

        val candidates = if (indexed.isEmpty()) {
            // Fresh install, or the index has not been built yet.
            instantProvider.zeroState(current.enabledSources, RECENT_LIMIT)
        } else {
            indexed
        }

        val sections = merger.merge(candidates, maxTotal = RECENT_LIMIT)
        return SearchResults(
            query = SearchQuery.Empty,
            sections = sections,
            phase = SearchPhase.LOCAL_INDEX,
            settling = false,
            totalCount = sections.sumOf { it.results.size },
        )
    }

    private companion object {
        const val TAG = "ZeroState"
        const val RECENT_LIMIT = 10
    }
}
