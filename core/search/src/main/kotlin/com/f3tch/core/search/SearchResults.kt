package com.f3tch.core.search

import androidx.compose.runtime.Immutable
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * A snapshot of what f3tch currently knows about one query.
 *
 * Emitted repeatedly as each phase lands, so the UI can show the instant
 * results immediately and fill in behind them. [settling] is what lets the UI
 * distinguish "no results" from "not finished looking yet" — the difference
 * between showing an empty state and showing nothing.
 */
@Immutable
data class SearchResults(
    val query: SearchQuery,
    val sections: ImmutableList<ResultSection>,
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
            sections = persistentListOf(),
            phase = SearchPhase.INSTANT,
            settling = false,
            totalCount = 0,
        )
    }
}

/** One category's worth of results. */
@Immutable
data class ResultSection(
    val category: ResultCategory,
    val results: ImmutableList<SearchResult>,
    /** True when results were dropped by the category cap. */
    val truncated: Boolean = false,
    /**
     * Overrides the category's own name. Used by the zero state, whose groups
     * are "Most used" and "Recent" rather than "Apps" and "Files" — they are
     * cut by how the user reached for something, not by what it is.
     */
    val label: String? = null,
    val layout: SectionLayout = SectionLayout.LIST,
)

/** How a section's results are laid out. */
enum class SectionLayout {
    /** Full-width rows. Every section while searching. */
    LIST,

    /**
     * A single row of icon tiles.
     *
     * Only for short, fixed sets the user hits from memory. A tile carries an
     * icon and a one-word label and nothing else, so it is useless for a
     * result you have to read — which is why search results never use it.
     */
    TILES,
}
