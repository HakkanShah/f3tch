package com.f3tch.core.index

import com.f3tch.core.common.text.QueryParser
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId

/**
 * Guards the string handed to the index.
 *
 * AppSearch parses the query text with its own grammar. Anything that reaches
 * it carrying `:`, `-`, `(`, `)`, `"` or an uppercase boolean keyword is at
 * best interpreted as an operator and at worst rejected — and a rejected
 * query returns zero results rather than an error, which is invisible until
 * a user reports that search does not work.
 */
class QueryExpressionTest {

    private val parser = QueryParser { ZoneId.of("UTC") }

    private val operatorChars = listOf(':', '(', ')', '"', '*', '-')

    @Test
    fun `normalised queries carry no operator characters`() {
        val nasty = listOf(
            "wi-fi settings",
            "report (final)",
            "a:b",
            "\"quoted phrase\"",
            "c++ notes",
            "50% off",
            "email@example.com",
            "path/to/file",
            "emoji 😀 test",
        )
        nasty.forEach { raw ->
            val expression = parser.parse(raw).normalized
            operatorChars.forEach { ch ->
                assertThat(expression).doesNotContain(ch.toString())
            }
        }
    }

    @Test
    fun `boolean keywords survive only in lowercase`() {
        // AppSearch's AND/OR/NOT are uppercase-only, so a lowercased word is
        // just a word. This is what makes "rock AND roll" safe to pass through.
        val expression = parser.parse("rock AND roll OR NOT jazz").normalized
        assertThat(expression).doesNotContain("AND")
        assertThat(expression).doesNotContain("OR")
        assertThat(expression).doesNotContain("NOT")
        assertThat(expression).contains("rock")
        assertThat(expression).contains("jazz")
    }

    @Test
    fun `an all-punctuation query reduces to empty rather than to operators`() {
        listOf("---", ":::", "((()))", "\"\"\"", "***").forEach { raw ->
            assertThat(parser.parse(raw).normalized).isEmpty()
        }
    }
}
