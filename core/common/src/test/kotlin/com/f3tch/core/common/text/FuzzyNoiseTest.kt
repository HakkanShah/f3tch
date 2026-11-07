package com.f3tch.core.common.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests built from a real screenshot.
 *
 * Typing "reel" on a device returned Screen Lock, ORoaming, Google One, Keep
 * notes, Meet and RailOne above the audio files actually named "Reel...".
 * Two separate faults produced that: a flat two-edit typo allowance, which on
 * a four-letter query lets half the word differ, and subsequence matching
 * that was happy to start in the middle of a word.
 */
class FuzzyNoiseTest {

    private val noise = listOf(
        "screen lock",
        "oroaming",
        "google one",
        "keep notes",
        "meet",
        "railone",
        "rail one",
    )

    @Test
    fun `reel does not match the apps it used to`() {
        noise.forEach { target ->
            assertEquals(
                "\"reel\" should not match \"$target\"",
                Fuzzy.NO_MATCH,
                Fuzzy.score("reel", target),
                0f,
            )
        }
    }

    @Test
    fun `reel still matches what it should`() {
        assertTrue(Fuzzy.score("reel", "reelaudio 10070") > 0f)
        assertTrue(Fuzzy.score("reel", "reel") > 0f)
        assertTrue(Fuzzy.score("reel", "reels") > 0f)
    }

    @Test
    fun `abbreviations from the front of words still work`() {
        // The subsequence path exists for these; the word-boundary rule must
        // not take them with it.
        assertTrue("gcal -> google calendar", Fuzzy.score("gcal", "google calendar") > 0f)
        assertTrue("gdoc -> google docs", Fuzzy.score("gdoc", "google docs") > 0f)
    }

    @Test
    fun `a genuine typo is still forgiven once the query is long enough`() {
        assertTrue("gmial -> gmail", Fuzzy.score("gmial", "gmail") > 0f)
        assertTrue("calender -> calendar", Fuzzy.score("calender", "calendar") > 0f)
    }

    @Test
    fun `a short query gets no typo latitude at all`() {
        // Three characters can reach almost anything within one edit.
        assertEquals(Fuzzy.NO_MATCH, Fuzzy.score("abc", "abd"), 0f)
    }
}
