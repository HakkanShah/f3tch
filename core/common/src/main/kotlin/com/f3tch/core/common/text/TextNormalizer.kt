package com.f3tch.core.common.text

import java.text.Normalizer
import java.util.Locale

/**
 * Canonicalises text for indexing and matching.
 *
 * Everything that reaches the index and everything the user types goes through
 * here, so the two can never disagree about what "the same text" means. The
 * rules are deliberately conservative — aggressive stemming makes a launcher
 * feel broken ("sett" should not match "settle" before "Settings").
 */
object TextNormalizer {

    private val diacritics = Regex("\\p{Mn}+")
    private val nonAlphaNum = Regex("[^\\p{L}\\p{N}]+")
    private val camelBoundary = Regex("(?<=[\\p{Ll}\\p{N}])(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})")

    /**
     * Lower-cases, strips accents and collapses punctuation to single spaces.
     *
     * NFKD then dropping combining marks means "Pokémon" and "Pokemon" collide,
     * which is what a user who typed the latter expects.
     */
    fun normalize(input: String): String {
        if (input.isEmpty()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFKD)
        val stripped = diacritics.replace(decomposed, "")
        return nonAlphaNum.replace(stripped, " ")
            .trim()
            .lowercase(Locale.ROOT)
    }

    /** [normalize] then split on whitespace. Empty input yields an empty list. */
    fun tokenize(input: String): List<String> {
        val n = normalize(input)
        if (n.isEmpty()) return emptyList()
        return n.split(' ').filter { it.isNotEmpty() }
    }

    /**
     * Splits camel/Pascal case into separate words *before* normalising, so
     * "WhatsApp" also becomes "whats app" and "PlayStore" matches "store".
     */
    fun splitCamelCase(input: String): List<String> {
        if (input.isEmpty()) return emptyList()
        return camelBoundary.split(input)
            .flatMap { tokenize(it) }
            .filter { it.isNotEmpty() }
    }

    /**
     * First letter of each token: "Google Play Store" -> "gps".
     *
     * Initials are a primary way people launch apps, so they are indexed as an
     * explicit keyword rather than left to fuzzy matching to discover.
     */
    fun initials(input: String): String {
        val tokens = tokenize(input)
        if (tokens.size < 2) return ""
        return tokens.joinToString("") { it.first().toString() }
    }

    /**
     * Every term worth indexing for a display label: the normalised whole, its
     * tokens, camel-case splits and initials, de-duplicated.
     */
    fun indexTerms(label: String, extra: List<String> = emptyList()): List<String> {
        val out = LinkedHashSet<String>()
        normalize(label).takeIf { it.isNotEmpty() }?.let(out::add)
        out += tokenize(label)
        out += splitCamelCase(label)
        initials(label).takeIf { it.length >= 2 }?.let(out::add)
        extra.forEach { e ->
            normalize(e).takeIf { it.isNotEmpty() }?.let(out::add)
            out += tokenize(e)
        }
        return out.filter { it.isNotBlank() }
    }

    /**
     * The term a prefix query should be built from. AppSearch prefix queries
     * operate per-token, so we hand it the last (partial) token and treat the
     * earlier ones as complete.
     */
    fun prefixQuery(input: String): String {
        val tokens = tokenize(input)
        if (tokens.isEmpty()) return ""
        return buildString {
            tokens.forEachIndexed { i, t ->
                if (i > 0) append(' ')
                append(t)
                if (i == tokens.lastIndex) append('*')
            }
        }
    }
}
