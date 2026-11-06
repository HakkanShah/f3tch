package com.f3tch.core.common.text

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FuzzyTest {

    @Test
    fun `exact match scores highest`() {
        assertThat(Fuzzy.score("maps", "maps")).isEqualTo(1f)
    }

    @Test
    fun `match kinds are strictly ordered regardless of length`() {
        // This is the property the whole band scheme exists to guarantee: a
        // better *kind* of match must never lose to a worse kind, whatever
        // the string lengths.
        val prefix = Fuzzy.score("set", "settings")
        val wordPrefix = Fuzzy.score("set", "device settings")
        val substring = Fuzzy.score("ett", "settings")
        val subsequence = Fuzzy.score("stng", "settings")

        assertThat(prefix).isGreaterThan(wordPrefix)
        assertThat(wordPrefix).isGreaterThan(substring)
        assertThat(substring).isGreaterThan(subsequence)
        assertThat(subsequence).isGreaterThan(Fuzzy.NO_MATCH)
    }

    @Test
    fun `shorter target wins among equally good prefix matches`() {
        // "Maps" should beat "Maps Go" for the query "maps".
        assertThat(Fuzzy.score("map", "maps")).isGreaterThan(Fuzzy.score("map", "maps go"))
    }

    @Test
    fun `initials match`() {
        assertThat(Fuzzy.score("gps", "google play store")).isGreaterThan(Fuzzy.NO_MATCH)
    }

    @Test
    fun `transposition typos still match`() {
        // A swap is one edit, not two; "gmial" is a very common typo and must
        // not fall out of the match window.
        assertThat(Fuzzy.score("gmial", "gmail")).isGreaterThan(Fuzzy.NO_MATCH)
    }

    @Test
    fun `unrelated strings do not match`() {
        assertThat(Fuzzy.score("calculator", "spotify")).isEqualTo(Fuzzy.NO_MATCH)
        assertThat(Fuzzy.score("zzz", "settings")).isEqualTo(Fuzzy.NO_MATCH)
    }

    @Test
    fun `short queries do not get typo tolerance`() {
        // With 3 characters, an edit is more likely a different word than a
        // typo; tolerating it would flood results.
        assertThat(Fuzzy.score("abc", "xyz")).isEqualTo(Fuzzy.NO_MATCH)
    }

    @Test
    fun `empty inputs never match`() {
        assertThat(Fuzzy.score("", "settings")).isEqualTo(Fuzzy.NO_MATCH)
        assertThat(Fuzzy.score("settings", "")).isEqualTo(Fuzzy.NO_MATCH)
    }

    @Test
    fun `all tokens must match for a multi-token query`() {
        val targets = listOf("google", "play", "store")
        assertThat(Fuzzy.scoreTokens(listOf("goo", "pl"), targets)).isGreaterThan(Fuzzy.NO_MATCH)
        // "zzz" matches nothing, so the whole query fails rather than scoring
        // on partial credit.
        assertThat(Fuzzy.scoreTokens(listOf("goo", "zzz"), targets)).isEqualTo(Fuzzy.NO_MATCH)
    }

    @Test
    fun `bounded edit distance abandons early for distant strings`() {
        // Correctness of the band optimisation: anything beyond max returns
        // max + 1 rather than the true distance.
        assertThat(Fuzzy.boundedEditDistance("kitten", "sitting", 2)).isEqualTo(3)
        assertThat(Fuzzy.boundedEditDistance("abc", "abc", 2)).isEqualTo(0)
        assertThat(Fuzzy.boundedEditDistance("abc", "abd", 2)).isEqualTo(1)
        assertThat(Fuzzy.boundedEditDistance("ab", "ba", 2)).isEqualTo(1) // transposition
    }

    @Test
    fun `subsequence quality rewards contiguous early matches`() {
        val contiguous = Fuzzy.subsequenceQuality("set", "settings")
        val scattered = Fuzzy.subsequenceQuality("sts", "settings")
        assertThat(contiguous).isNotNull()
        assertThat(scattered).isNotNull()
        assertThat(contiguous!!).isGreaterThan(scattered!!)
    }

    @Test
    fun `subsequence returns null when characters are out of order`() {
        assertThat(Fuzzy.subsequenceQuality("tes", "settings")).isNull()
    }

    @Test
    fun `scores stay within range`() {
        val cases = listOf(
            "a" to "settings", "settings" to "settings", "sett" to "device settings",
            "xyz" to "settings", "gps" to "google play store",
        )
        cases.forEach { (q, t) ->
            val score = Fuzzy.score(q, t)
            assertThat(score).isAtLeast(0f)
            assertThat(score).isAtMost(1f)
        }
    }
}
