package com.f3tch.core.search

import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult

/**
 * A snapshot of what f3tch currently knows about one query.
 *
 * Emitted repeatedly as each phase lands, so the UI can show the instant
 * results immediately and fill in behind them. [settling] is what lets the UI
 * distinguish "no results" from "not finished looking yet" — the difference
 * between showing an empty state and showing nothing.
 */
data class SearchResults(
    val query: SearchQuery,
    val sections: List<ResultSection>,
    /** The furthest phase that has reported. */
    val phase: SearchPhase,
    /** True while later phases may still add results. */
    val settling: Boolean,
    val totalCount: Int,
) {
    val isEmpty: Boolean get() = totalCount == 0

    /** Flattened, in display order. Used for keyboard navigation. */
    val flat: List<SearchResult> get() = sections.flatMap { it.results }

    companion object {
        fun empty(query: SearchQuery = SearchQuery.Empty) = SearchResults(
            query = query,
            sections = emptyList(),
            phase = SearchPhase.INSTANT,
            settling = false,
            totalCount = 0,
        )
    }
}

/** One category's worth of results. */
data class ResultSection(
    val category: ResultCategory,
    val results: List<SearchResult>,
    /** True when results were dropped by the category cap. */
    val truncated: Boolean = false,
)
