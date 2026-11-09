package com.f3tch.core.search

import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.text.QueryParser
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.database.dao.InteractionDao
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.AppSearchIndex
import com.f3tch.core.index.QueryEngine
import com.f3tch.core.index.ranking.InteractionStats
import com.f3tch.core.index.ranking.Scorer
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The staged search pipeline.
 *
 * ### Three waves, and why
 *
 * A search box that waits for I/O before showing anything feels broken no
 * matter how fast the I/O is, because the user's own typing is the fastest
 * thing in the system. So f3tch answers in three waves and shows each as it
 * lands:
 *
 *  1. **Instant** — synchronous, in-memory, no debounce at all. Apps and system
 *     actions, matched against pre-normalised terms. Runs in the same frame as
 *     the keystroke, so there is always something on screen immediately.
 *  2. **Local index** — AppSearch, after [INDEX_DEBOUNCE_MS]. The debounce is
 *     deliberately below the threshold of perception: long enough to coalesce
 *     a burst of fast typing into one query, short enough that nobody waits
 *     for it.
 *  3. **Live** — network-backed sources, after [LIVE_DEBOUNCE_MS] and only once
 *     the query is long enough to be worth a request. This is where the real
 *     cost is, so this is where the real debounce is.
 *
 * ### Cancellation
 *
 * The whole thing hangs off a single [flatMapLatest], so a new keystroke
 * cancels every in-flight phase of the previous one — the AppSearch query, the
 * interaction lookup, any pending network call. Nothing is wasted and nothing
 * from a stale query can arrive late and overwrite fresh results.
 *
 * ### Why the index results are re-scored here
 *
 * AppSearch has already ranked them, but it cannot know the user's interaction
 * history (which lives in Room and changes without the document changing) or
 * apply match-kind ordering. Re-scoring a page of ~40 candidates costs
 * microseconds and is what makes the ordering feel intentional.
 */
@Singleton
class UnifiedSearch @Inject constructor(
    private val index: AppSearchIndex,
    private val queryEngine: QueryEngine,
    private val scorer: Scorer,
    private val merger: ResultMerger,
    private val interactionDao: InteractionDao,
    private val settings: SettingsRepository,
    private val queryParser: QueryParser,
    private val instantProvider: InstantResultProvider,
    private val liveProvider: LiveResultProvider,
    private val zeroState: ZeroStateProvider,
    private val time: TimeSource,
    @Dispatcher(F3tchDispatcher.DEFAULT) private val dispatcher: CoroutineDispatcher,
) {

    /**
     * Observes [rawQueries] and emits progressively-complete results.
     *
     * @param rawQueries exactly what the user has typed, one emission per
     *   change. No debouncing by the caller — the pipeline owns that, because
     *   each phase wants a different one.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(rawQueries: Flow<String>): Flow<SearchResults> =
        rawQueries
            .distinctUntilChanged()
            .map(queryParser::parse)
            .flatMapLatest { query -> searchStaged(query) }
            /*
             * An error boundary, and not an optional one.
             *
             * This flow is consumed through `stateIn(scope)`. Without a
             * `catch`, any throw anywhere in the pipeline — a corrupt index, a
             * provider that changed behaviour, a parse failure on unusual
             * input — cancels the collecting scope and, on a ViewModel or
             * service scope, takes the process with it. A search box must
             * degrade to "no results", never to a crash.
             */
            .catch { throwable ->
                F3tchLog.e(TAG, "search pipeline failed; emitting empty results", throwable)
                emit(SearchResults.empty())
            }
            .flowOn(dispatcher)

    private fun searchStaged(query: SearchQuery): Flow<SearchResults> = channelFlow {
        if (query.isBlank) {
            val zero = runCatching { zeroState.load() }
                .onFailure { F3tchLog.w(TAG, "zero state failed", it) }
                .getOrDefault(SearchResults.empty())
            send(zero)
            return@channelFlow
        }

        val current = runCatching { settings.settings.first() }
            .onFailure { F3tchLog.w(TAG, "settings unavailable; using defaults", it) }
            .getOrDefault(com.f3tch.core.datastore.F3tchSettings.Defaults)
        val accumulated = LinkedHashMap<String, SearchResult>(64)

        // --- Wave 1: instant, synchronous ------------------------------------
        val instant = instantProvider.results(query, current.enabledSources)
        accumulated.putAllByKey(instant)
        // The web row is cheap and local, so it ships with the first wave: the
        // "search the web for X" affordance should never appear late.
        if (current.webFallbackEnabled) {
            accumulated.putAllByKey(liveProvider.webRow(query, current))
        }
        send(snapshot(query, accumulated, SearchPhase.INSTANT, settling = true))

        // --- Wave 2: local index ---------------------------------------------
        delay(INDEX_DEBOUNCE_MS)
        val indexed = runCatching { queryIndex(query, current.enabledSources, current.showSnippets) }
            .onFailure { F3tchLog.w(TAG, "index query failed", it) }
            .getOrDefault(emptyList())
        accumulated.putAllByKey(indexed)

        val hasLive = liveProvider.hasNetworkSources(current.enabledSources)
        send(
            snapshot(
                query,
                accumulated,
                SearchPhase.LOCAL_INDEX,
                settling = hasLive && query.normalized.length >= LIVE_MIN_LENGTH,
            ),
        )

        // --- Wave 3: live / network -----------------------------------------
        if (!hasLive || query.normalized.length < LIVE_MIN_LENGTH) return@channelFlow
        delay(LIVE_DEBOUNCE_MS)
        val live = runCatching { liveProvider.results(query, current) }
            .onFailure { F3tchLog.w(TAG, "live query failed", it) }
            .getOrDefault(emptyList())
        accumulated.putAllByKey(live)
        send(snapshot(query, accumulated, SearchPhase.REMOTE, settling = false))
    }

    private suspend fun queryIndex(
        query: SearchQuery,
        enabled: Set<SourceId>,
        allowSnippets: Boolean,
    ): List<SearchResult> {
        val expression = queryEngine.queryExpression(query)
        if (expression.isBlank()) return emptyList()

        /*
         * Two attempts, and the second one exists because of a real failure.
         *
         * A SearchSpec that the backing index rejects does not surface as an
         * error the user can see — the query throws, the caller catches, and
         * the result is an empty list that is indistinguishable from "nothing
         * matched". That is how f3tch shipped unable to find contacts, files
         * or mail while still listing apps and the web row, which come from
         * memory and never touch the index.
         *
         * So a query that comes back empty is retried once with the barest
         * possible spec. If the normal spec was rejected the user still gets
         * their results; if the index genuinely has no match both return
         * empty and the retry costs one cheap call on a query that found
         * nothing anyway.
         */
        var scored = runCatching {
            index.query(expression, queryEngine.buildSpec(query), QueryEngine.DEFAULT_PAGE_SIZE)
        }.onFailure { F3tchLog.w(TAG, "primary search spec failed", it) }
            .getOrDefault(emptyList())

        if (scored.isEmpty()) {
            scored = runCatching {
                index.query(
                    expression,
                    queryEngine.buildFallbackSpec(),
                    QueryEngine.DEFAULT_PAGE_SIZE,
                )
            }.onFailure { F3tchLog.w(TAG, "fallback search spec failed too", it) }
                .getOrDefault(emptyList())
            if (scored.isNotEmpty()) {
                F3tchLog.w(TAG, "primary spec returned nothing; fallback found ${scored.size}")
            }
        }

        if (scored.isEmpty()) return emptyList()

        // One batched lookup for the whole page rather than one per row.
        val keys = scored.map { interactionKey(it.document.sourceId, it.document.id) }
        val stats = interactionDao.forKeys(keys).associate { entity ->
            entity.resultKey to InteractionStats(
                openCount = entity.openCount,
                lastOpenedAtMillis = entity.lastOpenedAtMillis,
                impressionsWithoutOpen = entity.impressionsWithoutOpen,
            )
        }

        return scored.mapNotNull { candidate ->
            val doc = candidate.document
            // A source switched off since the last sync may still have
            // documents in the index until the next maintenance pass, so the
            // live setting is authoritative at query time, not the index.
            if (doc.sourceId !in enabled) return@mapNotNull null
            if (!query.filters.allows(doc.sourceId)) return@mapNotNull null
            if (!query.filters.allows(doc.timestamp)) return@mapNotNull null
            query.filters.fileType?.let { ext ->
                if (!doc.matchesFileType(ext)) return@mapNotNull null
            }

            val key = interactionKey(doc.sourceId, doc.id)
            val score = scorer.score(
                query = query,
                document = doc,
                indexSignal = candidate.rankingSignal,
                interactions = stats[key] ?: InteractionStats.NONE,
            )
            doc.toResult(
                score = score,
                snippet = candidate.snippet.takeIf { allowSnippets && doc.sensitivity.snippetAllowed },
                phase = SearchPhase.LOCAL_INDEX,
            )
        }
    }

    private fun snapshot(
        query: SearchQuery,
        accumulated: Map<String, SearchResult>,
        phase: SearchPhase,
        settling: Boolean,
    ): SearchResults {
        val sections = merger.merge(accumulated.values.toList())
        return SearchResults(
            query = query,
            sections = sections,
            phase = phase,
            settling = settling,
            totalCount = sections.sumOf { it.results.size },
        )
    }

    /** Records that a result was opened, for ranking and for AppSearch usage. */
    suspend fun recordOpen(result: SearchResult) {
        val now = time.nowMillis()
        val key = interactionKey(result.sourceId, result.id)
        runCatching { interactionDao.recordOpen(key, result.sourceId.key, now) }
            .onFailure { F3tchLog.w(TAG, "failed to record open", it) }
        if (result.sourceId in SourceId.indexed) {
            index.reportUsage(result.sourceId, result.id, now)
        }
    }

    /**
     * Drops what f3tch remembers about having opened [result].
     *
     * Only the interaction row: the document stays in the index and the thing
     * itself is untouched. That is the whole scope of "remove from recents" —
     * and opening it again will put it back.
     */
    suspend fun forget(result: SearchResult) {
        val key = interactionKey(result.sourceId, result.id)
        runCatching { interactionDao.deleteByKey(key) }
            .onFailure { F3tchLog.w(TAG, "failed to forget $key", it) }
    }

    internal companion object {
        private const val TAG = "UnifiedSearch"

        /**
         * 40ms is about two and a half frames: enough to absorb a burst of
         * fast typing into a single index query, below the ~100ms where a
         * delay becomes perceptible as lag.
         */
        const val INDEX_DEBOUNCE_MS = 40L

        /**
         * 260ms is roughly the gap between words for a fast typist, so a
         * network request fires once per word rather than once per letter.
         */
        const val LIVE_DEBOUNCE_MS = 260L

        /** Below three characters a remote query is mostly noise and all cost. */
        const val LIVE_MIN_LENGTH = 3

        fun interactionKey(sourceId: SourceId, documentId: String): String =
            "${sourceId.key}:$documentId"
    }
}

private fun MutableMap<String, SearchResult>.putAllByKey(results: List<SearchResult>) {
    for (result in results) {
        val key = result.dedupeKey
        val existing = this[key]
        if (existing == null || result.score > existing.score) this[key] = result
    }
}

private fun IndexDocument.matchesFileType(extension: String): Boolean {
    if (title.endsWith(".$extension", ignoreCase = true)) return true
    return mimeType?.contains(extension, ignoreCase = true) == true
}

internal fun IndexDocument.toResult(
    score: Float,
    snippet: String?,
    phase: SearchPhase,
): SearchResult = SearchResult(
    id = id,
    sourceId = sourceId,
    category = category,
    title = title,
    subtitle = subtitle,
    snippet = snippet,
    icon = icon,
    launch = launch,
    timestamp = timestamp,
    sensitivity = sensitivity,
    score = score,
    phase = phase,
)

/** Documents whose snippets must never be rendered, belt-and-braces. */
internal fun Sensitivity.redactSnippets(): Boolean = !snippetAllowed
