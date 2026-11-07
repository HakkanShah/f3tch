package com.f3tch.core.common.text

import kotlin.math.max
import kotlin.math.min

/**
 * Match quality scoring for already-normalised text.
 *
 * Why hand-rolled rather than a library: a launcher needs *ordering* that
 * matches intent, not a generic edit distance. The scale below is tuned so
 * that strictly better match kinds always beat strictly worse ones, no matter
 * the lengths involved — a prefix hit can never lose to a subsequence hit.
 *
 * All inputs are expected to come from [TextNormalizer.normalize]; nothing here
 * normalises, so hot paths don't pay for it twice.
 */
object Fuzzy {

    const val NO_MATCH = 0f

    // Bands, not arbitrary constants: each kind of match occupies its own
    // range so cross-kind comparison is decided by kind first, length second.
    private const val EXACT = 1.00f
    private const val PREFIX_BASE = 0.85f
    private const val WORD_PREFIX_BASE = 0.70f
    private const val SUBSTRING_BASE = 0.55f
    private const val INITIALS_BASE = 0.50f
    private const val SUBSEQUENCE_BASE = 0.35f
    private const val TYPO_BASE = 0.20f

    /**
     * Edits allowed before a typo is treated as a different word, scaled to
     * the query's length.
     *
     * A flat allowance of 2 was wrong, and visibly so: on a four-letter query
     * it let half the word differ, so "reel" matched "meet", "keep" and
     * "rail" and the app list filled with things the user plainly had not
     * asked for. Two edits only start meaning "typo" rather than "different
     * word" once there are enough characters left over to still identify the
     * target.
     */
    private fun maxEditsFor(queryLength: Int): Int = when {
        queryLength < TYPO_MIN_LENGTH -> 0
        queryLength < 7 -> 1
        else -> 2
    }

    /** Below this a query is too short for any edit to be distinguishable. */
    private const val TYPO_MIN_LENGTH = 4

    /**
     * Scores [query] against [target] in `[0, 1]`, 0 meaning no match.
     *
     * Ordering, best first:
     *  1. exact equality
     *  2. target starts with query
     *  3. some word in target starts with query
     *  4. target contains query
     *  5. query equals target's initials
     *  6. query is a subsequence of target (fuzzy "gmal" -> "gmail")
     *  7. query is within [MAX_EDIT_DISTANCE] edits of target or one of its words
     */
    fun score(query: String, target: String): Float {
        if (query.isEmpty() || target.isEmpty()) return NO_MATCH
        if (query == target) return EXACT

        // Longer targets are mildly penalised within a band so that, among
        // equally-good matches, the tighter one wins ("Maps" over "Maps Go").
        val lengthFactor = (query.length.toFloat() / target.length.toFloat()).coerceIn(0f, 1f)

        if (target.startsWith(query)) {
            return band(PREFIX_BASE, lengthFactor)
        }

        val words = target.split(' ').filter { it.isNotEmpty() }
        if (words.size > 1 && words.any { it.startsWith(query) }) {
            return band(WORD_PREFIX_BASE, lengthFactor)
        }

        if (target.contains(query)) {
            return band(SUBSTRING_BASE, lengthFactor)
        }

        if (words.size > 1) {
            val initials = words.joinToString("") { it.first().toString() }
            if (initials == query) return band(INITIALS_BASE, 1f)
            if (initials.startsWith(query)) return band(INITIALS_BASE, lengthFactor)
        }

        subsequenceQuality(query, target)?.let { quality ->
            return band(SUBSEQUENCE_BASE, quality)
        }

        val maxEdits = maxEditsFor(query.length)
        if (maxEdits > 0) {
            val best = min(
                boundedEditDistance(query, target, maxEdits),
                words.minOfOrNull { boundedEditDistance(query, it, maxEdits) } ?: Int.MAX_VALUE,
            )
            if (best <= maxEdits) {
                val quality = 1f - (best.toFloat() / (maxEdits + 1).toFloat())
                return band(TYPO_BASE, quality)
            }
        }

        return NO_MATCH
    }

    /** Best score of [query] against any of [targets]. */
    fun bestScore(query: String, targets: Iterable<String>): Float {
        var best = NO_MATCH
        for (t in targets) {
            val s = score(query, t)
            if (s > best) best = s
            if (best == EXACT) break
        }
        return best
    }

    /**
     * Multi-token query: every token must match something, and the result is
     * the mean of each token's best score. "goo pl" matches "Google Play".
     */
    fun scoreTokens(queryTokens: List<String>, targets: Iterable<String>): Float {
        if (queryTokens.isEmpty()) return NO_MATCH
        val materialized = targets.toList()
        var sum = 0f
        for (token in queryTokens) {
            val s = bestScore(token, materialized)
            if (s == NO_MATCH) return NO_MATCH
            sum += s
        }
        return sum / queryTokens.size
    }

    /** Keeps a band's output strictly inside `[base, base + 0.15)`. */
    private fun band(base: Float, quality: Float): Float =
        base + 0.149f * quality.coerceIn(0f, 1f)

    /**
     * Returns a 0..1 quality if [query]'s characters appear in order in
     * [target], else null. Quality rewards matches that are contiguous and
     * start early, which is what makes subsequence hits feel non-random.
     *
     * The match must begin at a word boundary. People abbreviate from the
     * front of words — "gcal", "wapp" — and never from the middle, so a
     * subsequence starting mid-word is coincidence rather than intent:
     * without this, "reel" matched "sc**ree**n **l**ock" and the result list
     * filled with words that merely happened to share some letters.
     */
    internal fun subsequenceQuality(query: String, target: String): Float? {
        var qi = 0
        var firstMatch = -1
        var gaps = 0
        var lastIndex = -1
        for (ti in target.indices) {
            if (qi >= query.length) break
            if (target[ti] == query[qi]) {
                if (firstMatch < 0) {
                    if (ti != 0 && target[ti - 1] != ' ') continue
                    firstMatch = ti
                }
                if (lastIndex >= 0 && ti != lastIndex + 1) gaps++
                lastIndex = ti
                qi++
            }
        }
        if (qi < query.length) return null
        val span = (lastIndex - firstMatch + 1).coerceAtLeast(1)
        val density = query.length.toFloat() / span.toFloat()
        val earliness = 1f - (firstMatch.toFloat() / target.length.toFloat())
        val contiguity = 1f / (1f + gaps)
        return (0.5f * density + 0.25f * earliness + 0.25f * contiguity).coerceIn(0f, 1f)
    }

    /**
     * Damerau-Levenshtein distance, abandoned once it provably exceeds [max].
     *
     * Transpositions matter: "gmial"/"gmail" is one swap, and treating it as
     * two edits would push a very common typo out of the match window.
     */
    internal fun boundedEditDistance(a: String, b: String, max: Int): Int {
        if (a == b) return 0
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prevPrev = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)

        for (i in 1..a.length) {
            cur[0] = i
            val from = max(1, i - max)
            val to = min(b.length, i + max)
            // Cells outside the band are unreachable within `max`.
            if (from > 1) cur[from - 1] = max + 1
            var rowBest = max + 1
            for (j in from..to) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = min(
                    min(cur[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost,
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    v = min(v, prevPrev[j - 2] + 1)
                }
                cur[j] = v
                if (v < rowBest) rowBest = v
            }
            if (to < b.length) cur[to + 1] = max + 1
            if (rowBest > max) return max + 1

            val spare = prevPrev
            prevPrev = prev
            prev = cur
            cur = spare
        }
        return prev[b.length].coerceAtMost(max + 1)
    }
}
