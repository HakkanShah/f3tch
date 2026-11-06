package com.f3tch.core.index.ranking

import com.f3tch.core.common.text.Fuzzy
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchQuery
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln

/**
 * Final client-side re-ranking of the (small) candidate set.
 *
 * ### Why there is a second ranking pass at all
 *
 * The index does the heavy lifting — it has the term statistics and it decides
 * which page f3tch even sees. But three things can only be done here:
 *
 *  * **Match-kind ordering.** "Does the title *start with* what was typed" is
 *    worth more than any term-frequency argument, and BM25 has no notion of it.
 *    This is the difference between typing "ma" and getting "Maps" versus
 *    getting a document that happens to say "ma" six times.
 *  * **Per-user interaction history**, which changes without the document
 *    changing, so it cannot live in the document score.
 *  * **Cross-source fairness** — caps and dedupe are properties of the *set*,
 *    not of any one document.
 *
 * ### The weights
 *
 * They are deliberately few and named. Every term is normalised to `[0, 1]`
 * before weighting, so the weights below are directly comparable and the whole
 * function is unit-testable without a device. They sum to 1.0 so a perfect
 * score is 1.0 before the category multiplier.
 */
@Singleton
class Scorer @Inject constructor(
    private val time: TimeSource,
) {

    /**
     * @param interactions per-document interaction history, keyed by
     *   `"${sourceId.key}:${documentId}"`. Supplied by the caller (which owns
     *   the Room query) so this class stays pure and synchronous.
     */
    fun score(
        query: SearchQuery,
        document: IndexDocument,
        indexSignal: Double,
        interactions: InteractionStats = InteractionStats.NONE,
    ): Float {
        val textual = textualScore(query, document)
        // A zero textual score on a non-empty query means the index matched
        // something we do not consider a real match (e.g. only a body term).
        // Keep it, but heavily discounted, rather than dropping it: for long
        // queries the body match may be all there is.
        val textualFloor = if (query.isBlank) 0.5f else maxOf(textual, 0.05f)

        val relevance = normalizeIndexSignal(indexSignal)
        val recency = recencyScore(document.timestamp)
        val usage = usageScore(interactions)
        val exactness = exactnessBonus(query, document)

        val blended =
            W_TEXTUAL * textualFloor +
                W_RELEVANCE * relevance +
                W_RECENCY * recency +
                W_USAGE * usage +
                W_EXACTNESS * exactness

        return (blended * document.category.defaultWeight).coerceIn(0f, 2f)
    }

    /**
     * Match quality against the fields a user actually reads.
     *
     * Title dominates; keywords (initials, camel-case splits, package names)
     * are next; subtitle is a tiebreaker. Body is intentionally excluded here —
     * the index already scored it, and letting a long body compete with a title
     * is how "search feels random" happens.
     */
    private fun textualScore(query: SearchQuery, document: IndexDocument): Float {
        if (query.isBlank) return 0f
        val titleNorm = TextNormalizer.normalize(document.title)
        val titleScore = if (query.tokens.size <= 1) {
            Fuzzy.score(query.normalized, titleNorm)
        } else {
            Fuzzy.scoreTokens(query.tokens, listOf(titleNorm) + TextNormalizer.tokenize(document.title))
        }

        val keywordScore = if (document.keywords.isEmpty()) {
            0f
        } else {
            Fuzzy.bestScore(query.normalized, document.keywords) * KEYWORD_DISCOUNT
        }

        val subtitleScore = document.subtitle
            ?.let { Fuzzy.score(query.normalized, TextNormalizer.normalize(it)) * SUBTITLE_DISCOUNT }
            ?: 0f

        return maxOf(titleScore, keywordScore, subtitleScore).coerceIn(0f, 1f)
    }

    /**
     * Squashes AppSearch's unbounded ranking signal into `[0, 1]`.
     *
     * `x / (1 + x)` rather than a hard cap: it is monotonic over the whole
     * range, so no two distinct signals ever collide at the top, and it is
     * insensitive to how the expression in [com.f3tch.core.index.QueryEngine]
     * is scaled.
     */
    private fun normalizeIndexSignal(signal: Double): Float {
        if (signal <= 0.0) return 0f
        return (signal / (1.0 + signal)).toFloat().coerceIn(0f, 1f)
    }

    /** Same log decay as the static prior, but evaluated against "now". */
    private fun recencyScore(timestamp: Long): Float {
        if (timestamp <= 0L) return NEUTRAL_RECENCY
        val ageDays = (time.nowMillis() - timestamp).coerceAtLeast(0L) / 86_400_000.0
        return (1.0 / (1.0 + ln(1.0 + ageDays / 30.0))).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Blends how often a result was opened with how recently.
     *
     * Count alone makes the ranking ossify around whatever was popular months
     * ago; recency alone makes it thrash. `log1p` on the count and a 14-day
     * decay on the last-open time together behave like a slow-moving MRU.
     */
    private fun usageScore(stats: InteractionStats): Float {
        if (stats.openCount <= 0) return 0f
        val countTerm = (ln(1.0 + stats.openCount) / ln(1.0 + USAGE_SATURATION)).coerceAtMost(1.0)
        val lastTerm = if (stats.lastOpenedAtMillis <= 0L) {
            0.0
        } else {
            val ageDays = (time.nowMillis() - stats.lastOpenedAtMillis).coerceAtLeast(0L) / 86_400_000.0
            1.0 / (1.0 + ageDays / 14.0)
        }
        return (0.6 * countTerm + 0.4 * lastTerm).toFloat().coerceIn(0f, 1f)
    }

    /**
     * All-or-nothing bonuses for the cases where intent is unambiguous.
     *
     * Typing the exact name of an app, or a complete prefix of it, is a
     * statement; this makes sure nothing outranks it.
     */
    private fun exactnessBonus(query: SearchQuery, document: IndexDocument): Float {
        if (query.isBlank) return 0f
        val titleNorm = TextNormalizer.normalize(document.title)
        return when {
            titleNorm == query.normalized -> 1.0f
            titleNorm.startsWith(query.normalized) -> 0.75f
            document.category == ResultCategory.APPS &&
                document.keywords.any { it == query.normalized } -> 0.6f
            else -> 0f
        }
    }

    companion object {
        // Sum to 1.0. Changing these is a product decision, not a refactor.
        private const val W_TEXTUAL = 0.40f
        private const val W_RELEVANCE = 0.15f
        private const val W_RECENCY = 0.10f
        private const val W_USAGE = 0.20f
        private const val W_EXACTNESS = 0.15f

        /** A keyword hit is a weaker signal than the same hit on the title. */
        private const val KEYWORD_DISCOUNT = 0.9f
        private const val SUBTITLE_DISCOUNT = 0.6f

        /** Timestamp-less documents score here rather than worst. */
        private const val NEUTRAL_RECENCY = 0.35f

        /** Open count at which the usage term is treated as saturated. */
        private const val USAGE_SATURATION = 25.0
    }
}

/** Per-document interaction history used by [Scorer]. */
data class InteractionStats(
    val openCount: Int = 0,
    val lastOpenedAtMillis: Long = 0L,
    /**
     * Times this document was shown for a query and *not* opened. Reserved for
     * the negative-feedback term described in docs/ROADMAP.md; not yet applied
     * so that ranking stays explainable.
     */
    val impressionsWithoutOpen: Int = 0,
) {
    companion object {
        val NONE = InteractionStats()
    }
}
