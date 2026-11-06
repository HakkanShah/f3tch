package com.f3tch.core.index.ranking

import com.f3tch.core.common.text.QueryParser
import com.f3tch.core.common.time.FakeTimeSource
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SourceId
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.ZoneId
import java.util.concurrent.TimeUnit

class ScorerTest {

    private val now = 1_800_000_000_000L
    private val time = FakeTimeSource(now = now)
    private val scorer = Scorer(time)
    private val parser = QueryParser { ZoneId.of("UTC") }

    private fun doc(
        title: String,
        category: ResultCategory = ResultCategory.APPS,
        sourceId: SourceId = SourceId.INSTALLED_APPS,
        keywords: List<String> = emptyList(),
        timestamp: Long = 0L,
        subtitle: String? = null,
    ) = IndexDocument(
        id = title,
        sourceId = sourceId,
        category = category,
        title = title,
        subtitle = subtitle,
        keywords = keywords,
        timestamp = timestamp,
        launch = LaunchAction.LaunchApp("com.example.${title.hashCode()}"),
        icon = IconRef.None,
    )

    @Test
    fun `exact title match outranks a partial one`() {
        val query = parser.parse("maps")
        val exact = scorer.score(query, doc("Maps"), indexSignal = 1.0)
        val partial = scorer.score(query, doc("Maps Go"), indexSignal = 1.0)
        assertThat(exact).isGreaterThan(partial)
    }

    @Test
    fun `a title match outranks a same-score keyword match`() {
        val query = parser.parse("photos")
        val byTitle = scorer.score(query, doc("Photos"), indexSignal = 1.0)
        val byKeyword = scorer.score(
            query,
            doc("Gallery", keywords = listOf("photos")),
            indexSignal = 1.0,
        )
        assertThat(byTitle).isGreaterThan(byKeyword)
    }

    @Test
    fun `usage history lifts an otherwise equal result`() {
        val query = parser.parse("doc")
        val cold = scorer.score(query, doc("Document"), indexSignal = 1.0)
        val warm = scorer.score(
            query,
            doc("Document"),
            indexSignal = 1.0,
            interactions = InteractionStats(openCount = 12, lastOpenedAtMillis = now - 3_600_000L),
        )
        assertThat(warm).isGreaterThan(cold)
    }

    @Test
    fun `usage saturates so one favourite cannot dominate everything`() {
        val query = parser.parse("doc")
        val used25 = scorer.score(
            query, doc("Document"), 1.0,
            InteractionStats(openCount = 25, lastOpenedAtMillis = now),
        )
        val used500 = scorer.score(
            query, doc("Document"), 1.0,
            InteractionStats(openCount = 500, lastOpenedAtMillis = now),
        )
        // Beyond the saturation point extra opens buy almost nothing, which is
        // what stops a heavily-used app pinning itself to unrelated queries.
        assertThat(used500 - used25).isLessThan(0.02f)
    }

    @Test
    fun `recent content outranks stale content`() {
        val query = parser.parse("report")
        val recent = scorer.score(
            query,
            doc("Report", category = ResultCategory.FILES, timestamp = now - TimeUnit.DAYS.toMillis(1)),
            indexSignal = 1.0,
        )
        val old = scorer.score(
            query,
            doc("Report", category = ResultCategory.FILES, timestamp = now - TimeUnit.DAYS.toMillis(900)),
            indexSignal = 1.0,
        )
        assertThat(recent).isGreaterThan(old)
    }

    @Test
    fun `apps outrank files at equal textual relevance`() {
        val query = parser.parse("slack")
        val app = scorer.score(query, doc("Slack", category = ResultCategory.APPS), 1.0)
        val file = scorer.score(
            query,
            doc("Slack", category = ResultCategory.FILES, sourceId = SourceId.DEVICE_FILES),
            1.0,
        )
        assertThat(app).isGreaterThan(file)
    }

    @Test
    fun `the web fallback can never outrank a real local result`() {
        val query = parser.parse("something")
        val web = scorer.score(
            query,
            doc("something", category = ResultCategory.WEB, sourceId = SourceId.WEB),
            indexSignal = 10.0,
        )
        val local = scorer.score(query, doc("Something"), indexSignal = 0.1)
        assertThat(local).isGreaterThan(web)
    }

    @Test
    fun `a non-matching document is heavily discounted but not dropped`() {
        val query = parser.parse("xylophone")
        val score = scorer.score(query, doc("Calculator"), indexSignal = 2.0)
        assertThat(score).isGreaterThan(0f)
        val matching = scorer.score(query, doc("Xylophone"), indexSignal = 2.0)
        assertThat(matching).isGreaterThan(score * 2)
    }

    @Test
    fun `scores are bounded`() {
        val query = parser.parse("maps")
        val score = scorer.score(
            query,
            doc("Maps"),
            indexSignal = 1_000_000.0,
            interactions = InteractionStats(openCount = 10_000, lastOpenedAtMillis = now),
        )
        assertThat(score).isAtMost(2f)
        assertThat(score).isAtLeast(0f)
    }

    @Test
    fun `blank query does not crash and gives a neutral score`() {
        val score = scorer.score(com.f3tch.core.model.SearchQuery.Empty, doc("Maps"), 0.0)
        assertThat(score).isAtLeast(0f)
    }

    @Test
    fun `unknown timestamps rank between fresh and stale`() {
        val query = parser.parse("report")
        val unknown = scorer.score(
            query, doc("Report", category = ResultCategory.FILES, timestamp = 0L), 1.0,
        )
        val fresh = scorer.score(
            query,
            doc("Report", category = ResultCategory.FILES, timestamp = now),
            1.0,
        )
        val ancient = scorer.score(
            query,
            doc("Report", category = ResultCategory.FILES, timestamp = now - TimeUnit.DAYS.toMillis(3650)),
            1.0,
        )
        assertThat(unknown).isLessThan(fresh)
        assertThat(unknown).isGreaterThan(ancient)
    }
}
