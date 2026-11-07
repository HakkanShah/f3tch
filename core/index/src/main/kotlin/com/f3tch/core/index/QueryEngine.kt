package com.f3tch.core.index

import androidx.appsearch.app.SearchSpec
import com.f3tch.core.index.schema.F3tchSchema
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SourceId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Translates a [SearchQuery] into an AppSearch query string + [SearchSpec].
 *
 * ### Prefix matching
 *
 * The last token gets a trailing `*`. Without it, "set" would not match
 * "Settings" and the box would appear dead until the user finished typing the
 * word — unacceptable for a launcher. Earlier tokens are left exact because by
 * the time you have typed a space you have committed to that word.
 *
 * ### Ranking
 *
 * Three tiers, degrading gracefully by backend capability:
 *
 *  1. *Advanced ranking expression* when supported. This is the good path: it
 *     blends BM25-ish relevance with the document's static prior and with
 *     AppSearch's own usage counters, all inside the index, so the ordering of
 *     the page f3tch reads is already close to final.
 *  2. *Relevance score* otherwise.
 *
 * Either way [com.f3tch.core.index.ranking.Scorer] re-ranks the (small) page
 * client-side, because some signals — exact-prefix bonuses, the user's typed
 * casing, per-category caps — simply cannot be expressed in the index.
 *
 * ### Property weights
 *
 * A title match is worth far more than a body match. Expressing that as index
 * weights rather than post-hoc multipliers means the *page selection* is right,
 * not just the order within the page — which matters because f3tch only reads
 * the first page or two.
 */
@Singleton
class QueryEngine @Inject constructor(
    private val index: AppSearchIndex,
) {

    /**
     * The AppSearch query string for [query].
     *
     * Plain normalised tokens, with no trailing `*`. The spec sets
     * `TERM_MATCH_PREFIX`, which already treats every term as a prefix, so an
     * explicit wildcard is redundant — and every extra character in a query
     * string is another chance to hit the query language's grammar.
     *
     * Safety of the input is handled upstream: [TextNormalizer.normalize]
     * strips everything that is not a letter or digit, so the operators
     * AppSearch understands (`:`, `-`, `(`, `)`, `"`) can never reach the
     * parser, and the boolean keywords are uppercase-only so a lowercased
     * "and" is just a word.
     */
    fun queryExpression(query: SearchQuery): String {
        val base = query.normalized
        val from = query.filters.from
        // `from:` folds into the text rather than a property filter so it can
        // match a display name, an address local-part or a domain.
        return if (from.isNullOrBlank()) base else "$base $from".trim()
    }

    /**
     * Builds the spec for a unified search.
     *
     * ### Deliberately minimal, after this went wrong
     *
     * An earlier version added an advanced ranking expression, per-property
     * weights, and `setSearchSourceLogTag`. Searching then returned **nothing**
     * from the index — apps and the web row still appeared because those come
     * from memory, so the box looked alive while being broken.
     *
     * Two causes, both the same mistake. `setSearchSourceLogTag` is gated on
     * `Features.SEARCH_SPEC_SET_SEARCH_SOURCE_LOG_TAG` and throws where it is
     * unsupported — and it was called unconditionally. The ranking expression
     * is a *string* parsed by the index at query time, so a single unsupported
     * function in it fails the whole query at runtime with nothing to catch at
     * compile time.
     *
     * Neither was load-bearing. Ranking is done client-side by
     * [com.f3tch.core.index.ranking.Scorer], which can express match-kind
     * ordering and per-user history that an index expression cannot; the log
     * tag was telemetry. So the spec is now only what the index demonstrably
     * supports — the same shape as the count query, which worked throughout.
     *
     * Anything added back here needs testing on a device first. A spec that
     * fails produces zero results, not an error the user can see.
     */
    fun buildSpec(
        query: SearchQuery,
        resultsPerPage: Int = DEFAULT_PAGE_SIZE,
        wantSnippets: Boolean = query.normalized.length >= SNIPPET_MIN_QUERY,
    ): SearchSpec {
        val builder = SearchSpec.Builder()
            .addFilterSchemas(F3tchSchema.SCHEMA_TYPE)
            // Every term is a prefix: a search box that only matches whole
            // words feels broken while you are still typing.
            .setTermMatch(SearchSpec.TERM_MATCH_PREFIX)
            .setResultCountPerPage(resultsPerPage)
            .setRankingStrategy(SearchSpec.RANKING_STRATEGY_RELEVANCE_SCORE)
            .setOrder(SearchSpec.ORDER_DESCENDING)

        // Namespace filters are the cheapest narrowing there is: they exclude
        // whole sources before any term matching happens.
        namespacesFor(query).takeIf { it.isNotEmpty() }?.let { builder.addFilterNamespaces(it) }

        if (wantSnippets) {
            builder.setSnippetCount(resultsPerPage)
                .setSnippetCountPerProperty(1)
                .setMaxSnippetSize(MAX_SNIPPET_SIZE)
        }

        return builder.build()
    }

    /**
     * The barest spec that can possibly work: schema filter and nothing else.
     *
     * Used as a fallback when the normal spec returns no results at all. It
     * mirrors the count query, which is known to work on real devices, so if
     * this one also returns nothing the index genuinely has no match rather
     * than the spec having been rejected.
     */
    fun buildFallbackSpec(resultsPerPage: Int = DEFAULT_PAGE_SIZE): SearchSpec =
        SearchSpec.Builder()
            .addFilterSchemas(F3tchSchema.SCHEMA_TYPE)
            .setTermMatch(SearchSpec.TERM_MATCH_PREFIX)
            .setResultCountPerPage(resultsPerPage)
            .build()

    /**
     * Spec for the zero-state list shown before anything is typed: the most
     * recently used things, newest first, no term matching at all.
     */
    fun buildZeroStateSpec(resultsPerPage: Int = ZERO_STATE_PAGE_SIZE): SearchSpec =
        SearchSpec.Builder()
            .addFilterSchemas(F3tchSchema.SCHEMA_TYPE)
            .setRankingStrategy(SearchSpec.RANKING_STRATEGY_USAGE_LAST_USED_TIMESTAMP)
            .setOrder(SearchSpec.ORDER_DESCENDING)
            .setResultCountPerPage(resultsPerPage)
            .build()

    /** Namespaces to search, honouring `in:` filters. Empty means "all". */
    private fun namespacesFor(query: SearchQuery): List<String> {
        val filters = query.filters
        if (filters.isEmpty) return emptyList()
        val allowed = SourceId.indexed.filter { source ->
            filters.allows(source) && source.category != ResultCategory.WEB
        }
        // All indexed sources allowed == no filter needed.
        return if (allowed.size == SourceId.indexed.size) emptyList() else allowed.map { it.key }
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 40
        const val ZERO_STATE_PAGE_SIZE = 24
        private const val MAX_SNIPPET_SIZE = 160
        private const val SNIPPET_MIN_QUERY = 3
    }
}
