package com.f3tch.core.search

import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.time.RelativeTime
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.database.dao.InteractionDao
import com.f3tch.core.datastore.F3tchSettings
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.AppSearchIndex
import com.f3tch.core.index.QueryEngine
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.SourceId
import com.f3tch.sources.LiveSource
import com.f3tch.sources.SearchSource
import com.f3tch.sources.SourceRegistry
import com.f3tch.sources.web.WebSearchSource
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject
import javax.inject.Singleton
import com.f3tch.sources.actions.QuickActions
import com.f3tch.sources.accessibility.F3tchAccessibilityService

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

    /**
     * True when any live source would actually answer, i.e. whether wave 3 is
     * worth running at all.
     *
     * Takes the whole settings object rather than the enabled-source set,
     * because not every live source is governed by that set. Suggestions have
     * their own switch, and gating them on `enabledSources` meant they never
     * ran on an upgraded install: DEFAULT_ENABLED only applies when the key
     * is absent, so every existing user had a stored set that predated the
     * source and could never contain it. Fresh installs worked, upgrades did
     * not, which is the worst shape a bug can have.
     */
    fun hasNetworkSources(settings: F3tchSettings): Boolean =
        registry.live.any { live ->
            when (val id = (live as? SearchSource)?.id) {
                null, SourceId.WEB -> false
                SourceId.WEB_SUGGEST -> settings.webSuggestionsEnabled
                else -> id in settings.enabledSources
            }
        }

    suspend fun results(query: SearchQuery, settings: F3tchSettings): List<SearchResult> {
        val out = ArrayList<SearchResult>(8)
        for (live in registry.live) {
            val id = (live as? SearchSource)?.id ?: continue
            // The web row already shipped with wave 1.
            if (id == SourceId.WEB) continue
            // Suggestions carry their own switch and gate themselves on it;
            // they are deliberately not part of the enabled-source set, which
            // is about what gets indexed.
            if (id != SourceId.WEB_SUGGEST && id !in settings.enabledSources) continue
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
    private val quickActions: QuickActions,
    private val time: TimeSource,
) {

    /**
     * Two groups cut by *how the user reached for something*, not by what it
     * is: a fixed tile row they can hit from muscle memory, and a list of what
     * they touched last. Category grouping is wrong here — before a query
     * there is no question for "Files" to be the answer to.
     */
    suspend fun load(): SearchResults {
        val current = settings.settings.first()
        val now = time.nowMillis()

        // One index read serves every group. The page is larger than anything
        // shown because it is a lookup table keyed by interaction, not a list:
        // an app opened 200 times is still only one row in it.
        val byKey = runCatching {
            index.query(
                queryExpression = "",
                spec = queryEngine.buildZeroStateSpec(LOOKUP_PAGE),
                limit = LOOKUP_PAGE,
            )
        }.onFailure { F3tchLog.w(TAG, "zero-state index query failed", it) }
            .getOrDefault(emptyList())
            .associateBy { UnifiedSearch.interactionKey(it.document.sourceId, it.document.id) }

        fun lookup(key: String): com.f3tch.core.model.IndexDocument? =
            byKey[key]?.document?.takeIf { it.sourceId in current.enabledSources }

        val mostUsedKeys = runCatching { interactionDao.topByOpenCount(MIN_OPENS, TILE_LIMIT * 3) }
            .getOrDefault(emptyList())
        val ranked = mostUsedKeys
            .mapNotNull { lookup(it.resultKey) }
            // Tiles only work for things with a short name and a real icon. A
            // file tile reading "Invoice-20\u2026" tells the user nothing, so the
            // row stays apps-only and files wait for the list below.
            .filter { it.category == ResultCategory.APPS }
            .take(TILE_LIMIT)
            .map { it.toResult(score = 0f, snippet = null, phase = SearchPhase.LOCAL_INDEX) }

        // Top the row up to a full four.
        //
        // Ranked by opens alone it showed two tiles against four slots' worth
        // of empty space, because the ranking only knows about apps opened
        // *through f3tch* and a new install has barely any. A half-empty row
        // reads as something broken rather than as something still learning,
        // so the remainder comes from the live app list. Those are appended,
        // never interleaved, so a genuinely most-used app never loses its
        // place to a filler one.
        val mostUsed = if (ranked.size >= TILE_LIMIT) {
            ranked
        } else {
            val have = ranked.mapTo(HashSet()) { it.dedupeKey }
            val filler = instantProvider
                .zeroState(current.enabledSources, TILE_LIMIT * 4)
                .filter { it.category == ResultCategory.APPS && it.dedupeKey !in have }
            (ranked + filler).take(TILE_LIMIT)
        }

        val shown = mostUsed.mapTo(HashSet()) { UnifiedSearch.interactionKey(it.sourceId, it.id) }
        val recent = runCatching { interactionDao.mostRecent(RECENT_LIMIT * 2) }
            .getOrDefault(emptyList())
            // Repeating a tile as the first row below it wastes the most
            // valuable space in the panel on something already on screen.
            .filter { it.resultKey !in shown }
            .mapNotNull { entity ->
                lookup(entity.resultKey)?.toResult(
                    score = 0f, snippet = null, phase = SearchPhase.LOCAL_INDEX,
                )?.copy(reason = RelativeTime.shortAgo(entity.lastOpenedAtMillis, now))
            }
            .take(RECENT_LIMIT)

        val sections = buildList {
            // Actions first: they are fixed, so they are the one row whose
            // position never moves, which is what makes them hittable
            // without reading.
            // Read straight off the service rather than injected: it is a
            // live fact about whether Android has it bound right now, not a
            // dependency with a lifetime.
            val actions = quickActions.row(
                chosen = current.quickActions,
                serviceBound = F3tchAccessibilityService.isBound,
            )
            if (actions.isNotEmpty()) {
                add(
                    ResultSection(
                        category = ResultCategory.ACTIONS,
                        results = actions.toImmutableList(),
                        label = "Quick actions",
                        layout = SectionLayout.TILES,
                    ),
                )
            }
            if (mostUsed.size >= MIN_TILES) {
                add(
                    ResultSection(
                        category = ResultCategory.APPS,
                        results = mostUsed.toImmutableList(),
                        label = "Most used",
                        layout = SectionLayout.TILES,
                    ),
                )
            }
            if (recent.isNotEmpty()) {
                add(
                    ResultSection(
                        category = ResultCategory.APPS,
                        results = recent.toImmutableList(),
                        label = "Recent",
                    ),
                )
            }
        }

        // Fresh install, or an index that has not been built yet: nothing has
        // been opened, so there is no history to rank. Fall back to the live
        // alphabetical list rather than showing an empty panel.
        if (sections.isEmpty()) {
            val fallback = merger.merge(
                instantProvider.zeroState(current.enabledSources, RECENT_LIMIT),
                maxTotal = RECENT_LIMIT,
            )
            return SearchResults(
                query = SearchQuery.Empty,
                sections = fallback,
                phase = SearchPhase.LOCAL_INDEX,
                settling = false,
                totalCount = fallback.sumOf { it.results.size },
            )
        }

        return SearchResults(
            query = SearchQuery.Empty,
            sections = sections.toImmutableList(),
            phase = SearchPhase.LOCAL_INDEX,
            settling = false,
            totalCount = sections.sumOf { it.results.size },
        )
    }

    private companion object {
        const val TAG = "ZeroState"
        const val RECENT_LIMIT = 8

        /**
         * Twelve offered, about four visible: the row scrolls.
         *
         * Four was what fitted without scrolling, which meant the apps ranked
         * fifth onwards were discarded to keep a fixed row. They are worth
         * reaching; the first four keep their positions either way, since the
         * ranking is by open count rather than recency and so does not
         * reshuffle between opens.
         */
        const val TILE_LIMIT = 12

        /** Below this the row looks broken rather than merely short. */
        const val MIN_TILES = 4



        /**
         * One, not three. Same reason: requiring three opens of the same app
         * before it could earn a tile left the most-used row empty for a
         * week. A single open is weak evidence, but the row is ranked, so
         * weak evidence simply sorts last rather than showing something
         * wrong.
         */
        const val MIN_OPENS = 1

        const val LOOKUP_PAGE = 120
    }
}
