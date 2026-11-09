package com.f3tch.core.search

import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.SourceId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns a bag of scored results from several sources into the ordered,
 * grouped, capped list the UI renders.
 *
 * All the set-level decisions live here, separately from scoring, because they
 * are the ones that are about fairness rather than relevance:
 *
 *  * **De-duplication.** The same thing legitimately arrives twice — a PDF
 *    that is both on disk and in Drive, an app that matched both the instant
 *    pass and the index. Keyed on [SearchResult.dedupeKey] (what tapping it
 *    *does*), not on id, because that is the only definition under which two
 *    rows are genuinely the same row to a user.
 *  * **Category caps.** One source with thousands of documents would otherwise
 *    fill the panel. [ResultCategory.softCap] bounds each.
 *  * **Web pinned last.** The fallback is never allowed to outrank something
 *    the user actually has, whatever it scored.
 *
 * Pure and synchronous: no I/O, so it is trivially unit-testable and safe to
 * call on every emission of the staged search.
 */
@Singleton
class ResultMerger @Inject constructor() {

    fun merge(
        candidates: List<SearchResult>,
        maxTotal: Int = DEFAULT_MAX_TOTAL,
    ): ImmutableList<ResultSection> {
        if (candidates.isEmpty()) return persistentListOf()

        // Highest score wins a duplicate. LinkedHashMap keeps first-seen order
        // stable so that a re-merge with the same inputs is deterministic.
        val best = LinkedHashMap<String, SearchResult>(candidates.size)
        for (candidate in candidates) {
            val key = candidate.dedupeKey
            val existing = best[key]
            if (existing == null || candidate.score > existing.score) {
                // Keep the richer row when scores tie-break to the newcomer:
                // an index hit carries a snippet the instant pass lacks.
                best[key] = if (existing != null) candidate.mergeMetadata(existing) else candidate
            } else {
                best[key] = existing.mergeMetadata(candidate)
            }
        }

        val grouped = best.values.groupBy { it.category }
        val sections = ArrayList<ResultSection>(grouped.size)
        var budget = maxTotal

        for (category in ResultCategory.displayOrder) {
            if (category == ResultCategory.WEB) continue // appended last
            val rows = grouped[category] ?: continue
            if (budget <= 0) break
            val cap = minOf(category.softCap, budget)
            val sorted = rows.sortedByDescending { it.score }
            val taken = sorted.take(cap)
            if (taken.isEmpty()) continue
            budget -= taken.size
            sections += ResultSection(
                category = category,
                results = taken.toImmutableList(),
                truncated = sorted.size > taken.size,
            )
        }

        grouped[ResultCategory.WEB]?.let { webRows ->
            // Insertion order, deliberately not by score: wave 1 adds the
            // "search the web for this" row and wave 3 appends completions,
            // so this puts the user's own words first and the engine's
            // guesses under them, which is the order every search box uses.
            val taken = webRows.take(ResultCategory.WEB.softCap)
            if (taken.isNotEmpty()) {
                sections += ResultSection(ResultCategory.WEB, taken.toImmutableList())
            }
        }

        return sections.toImmutableList()
    }

    /**
     * Fills in fields the winning row is missing from the losing duplicate.
     *
     * The instant pass produces rows with no snippet and no secondary actions
     * (it has no index to get them from); the index pass produces rows that may
     * lack a resolved icon. Taking the union means a duplicate improves the
     * result rather than discarding half of it.
     */
    private fun SearchResult.mergeMetadata(other: SearchResult): SearchResult = copy(
        snippet = snippet ?: other.snippet,
        subtitle = subtitle ?: other.subtitle,
        secondaryActions = secondaryActions.ifEmpty { other.secondaryActions },
        timestamp = if (timestamp > 0L) timestamp else other.timestamp,
        // The earliest phase that found it is the honest one to report: it is
        // what determines how fast the user actually saw this row.
        phase = if (phase.ordinal <= other.phase.ordinal) phase else other.phase,
    )

    private companion object {
        /**
         * Rows across all categories. The overlay shows ~8 without scrolling;
         * 24 gives room to scroll without making the panel a browsing surface.
         */
        const val DEFAULT_MAX_TOTAL = 24
    }
}

/** Source ids whose rows should never be merged away by dedupe. */
internal val NEVER_DEDUPE: Set<SourceId> = setOf(SourceId.WEB)
