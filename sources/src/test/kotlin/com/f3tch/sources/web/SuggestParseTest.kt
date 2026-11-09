package com.f3tch.sources.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parser tests built from responses actually captured from each engine, not
 * from the shape the documentation claims. Google appends two further arrays
 * that DuckDuckGo does not, and a parser that reads by position rather than
 * by key is the only thing that survives both.
 *
 * Plain JVM tests, no Robolectric: the parser deliberately avoids org.json,
 * which ships in android.jar as a stub that throws under unit tests.
 */
class SuggestParseTest {

    // Captured verbatim from https://duckduckgo.com/ac/?q=invo&type=list
    private val duckDuckGo =
        """["invo",["invoice","involuntary petition","invoice template","invoice2go",""" +
            """"invokana","invoke","invoice fly","invocation"]]"""

    // Captured verbatim from suggestqueries.google.com, trailing arrays included
    private val google =
        """["invo",["invoice","invoice template","invo","invoke meaning",""" +
            """"invoice generator","invoice pricing.com","involuntary manslaughter"],[],""" +
            """{"google:suggestsubtypes":[[512,433],[512,433]]}]"""

    private fun parse(body: String) = SuggestResponse.parse(body, max = 6)

    @Test
    fun `parses duckduckgo`() {
        val out = parse(duckDuckGo)
        assertEquals("invoice", out.first())
        assertTrue(out.contains("invoice template"))
    }

    @Test
    fun `parses google, ignoring its trailing metadata arrays`() {
        val out = parse(google)
        assertEquals("invoice", out.first())
        assertTrue(out.contains("invoke meaning"))
    }

    @Test
    fun `caps the list`() {
        assertTrue("six is the display budget", parse(duckDuckGo).size <= 6)
    }

    @Test
    fun `survives every shape an engine can fail with`() {
        // A failing engine must never take the rest of the results down with
        // it: the device hits are what the user is actually waiting for.
        listOf("", "not json at all", "[]", """["invo"]""", """["invo",null]""",
               """{"error":"rate limited"}""", """["invo",["",null,"ok"]]""")
            .forEach { body ->
                val out = parse(body)
                assertTrue("blank entries must be dropped from $body", out.none { it.isBlank() })
            }
    }
}
