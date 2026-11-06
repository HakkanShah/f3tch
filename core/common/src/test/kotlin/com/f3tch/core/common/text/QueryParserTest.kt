package com.f3tch.core.common.text

import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SourceId
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId

class QueryParserTest {

    private val parser = QueryParser { ZoneId.of("UTC") }

    @Test
    fun `plain text has no filters`() {
        val query = parser.parse("quarterly report")
        assertThat(query.normalized).isEqualTo("quarterly report")
        assertThat(query.tokens).containsExactly("quarterly", "report")
        assertThat(query.filters.isEmpty).isTrue()
    }

    @Test
    fun `in operator narrows and is removed from the text`() {
        val query = parser.parse("in:drive invoice")
        // The operator must not leak into the text, or f3tch would search for
        // the literal string "in:drive".
        assertThat(query.normalized).isEqualTo("invoice")
        assertThat(query.filters.sources).containsExactly(SourceId.GOOGLE_DRIVE)
        assertThat(query.filters.categories).containsExactly(ResultCategory.CLOUD)
    }

    @Test
    fun `from and type operators are extracted`() {
        val query = parser.parse("from:alice type:PDF contract")
        assertThat(query.normalized).isEqualTo("contract")
        assertThat(query.filters.from).isEqualTo("alice")
        assertThat(query.filters.fileType).isEqualTo("pdf")
    }

    @Test
    fun `leading dot on a type is tolerated`() {
        assertThat(parser.parse("type:.pdf").filters.fileType).isEqualTo("pdf")
    }

    @Test
    fun `unknown operators are left in the text`() {
        // Colons appear in filenames and URLs; silently dropping them would be
        // worse than ignoring an unrecognised prefix.
        val query = parser.parse("weird:thing report")
        assertThat(query.normalized).contains("weird")
        assertThat(query.normalized).contains("thing")
        assertThat(query.filters.isEmpty).isTrue()
    }

    @Test
    fun `urls are not mistaken for operators`() {
        val query = parser.parse("https://example.com/a")
        assertThat(query.normalized).contains("example")
        assertThat(query.filters.isEmpty).isTrue()
    }

    @Test
    fun `relative dates resolve`() {
        val today = parser.parse("after:today meeting")
        assertThat(today.filters.afterEpochMillis).isNotNull()
        assertThat(today.normalized).isEqualTo("meeting")

        val absolute = parser.parse("before:2026-01-01")
        assertThat(absolute.filters.beforeEpochMillis).isNotNull()
    }

    @Test
    fun `malformed date is left as text`() {
        val query = parser.parse("after:notadate x")
        assertThat(query.filters.afterEpochMillis).isNull()
        assertThat(query.normalized).contains("notadate")
    }

    @Test
    fun `blank input yields the empty query`() {
        assertThat(parser.parse("")).isEqualTo(com.f3tch.core.model.SearchQuery.Empty)
        assertThat(parser.parse("   ")).isEqualTo(com.f3tch.core.model.SearchQuery.Empty)
    }

    @Test
    fun `single short token is treated as a likely app launch`() {
        assertThat(parser.parse("maps").looksLikeAppLaunch).isTrue()
        assertThat(parser.parse("maps directions").looksLikeAppLaunch).isFalse()
        assertThat(parser.parse("in:files maps").looksLikeAppLaunch).isFalse()
    }

    @Test
    fun `filters gate by category source and timestamp`() {
        val query = parser.parse("in:apps after:2026-01-01 x")
        assertThat(query.filters.allows(SourceId.INSTALLED_APPS)).isTrue()
        assertThat(query.filters.allows(SourceId.GMAIL)).isFalse()
        assertThat(query.filters.allows(0L)).isFalse() // unknown timestamp, bounded query
    }
}
