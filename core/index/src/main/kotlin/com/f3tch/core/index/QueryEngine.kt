package com.f3tch.core.index

import androidx.appsearch.app.SearchSpec
import com.f3tch.core.index.schema.F3tchSchema
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SourceId
import com.f3tch.core.common.text.TextNormalizer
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
     * Blend of relevance, the static per-document prior, and app-reported usage.
     *
     * `documentScore()` is 0..1000 (see [DocumentMapper.documentScore]) so it is
     * scaled down to sit alongside a relevance score of order 1. `usageCount`
     * is passed through `log` so that the difference between 1 and 5 launches
     * counts for much more than between 100 and 105 — otherwise a single
     * heavily-used app would pin itself to the top of every unrelated query.
     */
    private val rankingExpression: String =
        "this.relevanceScore() " +
            "+ 0.0012 * this.documentScore() " +
            "+ 0.45 * log(1 + this.usageCount($USAGE_TYPE_APP))"

    /** Weights per indexed property; absent properties default to 1.0. */
    private val propertyWeights: Map<String, Double> = mapOf(
        F3tchSchema.TITLE to 5.0,
        F3tchSchema.KEYWORDS to 3.0,
        F3tchSchema.EMAILS to 2.5,
        F3tchSchema.SUBTITLE to 1.5,
        F3tchSchema.BODY to 1.0,
    )

    /** The AppSearch query string for [query]. */
    fun queryExpression(query: SearchQuery): String {
        val base = TextNormalizer.prefixQuery(query.normalized)
        val from = query.filters.from
        // `from:` is folded into the text query rather than a property filter so
        // it can match a display name, an address local-part or a domain — the
        // RFC822 tokenizer on `emails` makes all three work.
        return if (from.isNullOrBlank()) base else listOf(base, from).filter { it.isNotEmpty() }.joinToString(" ")
    }

    /**
     * Builds the spec for a normal unified search.
     *
     * @param resultsPerPage how many rows to fetch per page; keep small, the
     *   overlay shows a handful and every extra row is deserialisation work on
     *   the critical path.
     * @param wantSnippets snippets cost extra work in the index, so they are
     *   only requested when the query is long enough that a highlight actually
     *   helps the user tell two results apart.
     */
    fun buildSpec(
        query: SearchQuery,
        resultsPerPage: Int = DEFAULT_PAGE_SIZE,
        wantSnippets: Boolean = query.normalized.length >= SNIPPET_MIN_QUERY,
    ): SearchSpec {
        val features = index.features
        val builder = SearchSpec.Builder()
            .addFilterSchemas(F3tchSchema.SCHEMA_TYPE)
            .setTermMatch(SearchSpec.TERM_MATCH_PREFIX)
            .setResultCountPerPage(resultsPerPage)
            .setOrder(SearchSpec.ORDER_DESCENDING)

        // Namespace filters are the cheapest possible narrowing: they exclude
        // whole sources before any term matching happens.
        namespacesFor(query).takeIf { it.isNotEmpty() }?.let { builder.addFilterNamespaces(it) }

        if (features.advancedRanking) {
            builder.setRankingStrategy(rankingExpression)
        } else {
            builder.setRankingStrategy(SearchSpec.RANKING_STRATEGY_RELEVANCE_SCORE)
        }

        if (features.propertyWeights) {
            builder.setPropertyWeights(F3tchSchema.SCHEMA_TYPE, propertyWeights)
        }

        if (wantSnippets) {
            builder.setSnippetCount(resultsPerPage)
                .setSnippetCountPerProperty(1)
                .setMaxSnippetSize(MAX_SNIPPET_SIZE)
        }

        // Spread results across sources instead of letting one namespace fill
        // the page. Without this, a 40k-document media library buries Drive.
        builder.setResultGrouping(
            SearchSpec.GROUPING_TYPE_PER_NAMESPACE,
            MAX_PER_NAMESPACE,
        )

        builder.setSearchSourceLogTag(LOG_TAG)
        return builder.build()
    }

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
            .setResultGrouping(SearchSpec.GROUPING_TYPE_PER_NAMESPACE, ZERO_STATE_PER_NAMESPACE)
            .setSearchSourceLogTag(LOG_TAG)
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
        /**
         * AppSearch's usage-report type for app-reported usage (as opposed to
         * system-reported). f3tch reports its own launches, so this is the
         * counter that matters.
         */
        internal const val USAGE_TYPE_APP = 1

        const val DEFAULT_PAGE_SIZE = 40
        const val ZERO_STATE_PAGE_SIZE = 24
        private const val MAX_PER_NAMESPACE = 8
        private const val ZERO_STATE_PER_NAMESPACE = 4
        private const val MAX_SNIPPET_SIZE = 160
        private const val SNIPPET_MIN_QUERY = 3
        private const val LOG_TAG = "f3tch-unified"
    }
}
