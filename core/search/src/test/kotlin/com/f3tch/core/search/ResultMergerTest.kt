package com.f3tch.core.search

import com.f3tch.core.model.IconRef
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.SecondaryAction
import com.f3tch.core.model.SourceId
import com.google.common.truth.Truth.assertThat
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

class ResultMergerTest {

    private val merger = ResultMerger()

    private fun result(
        id: String,
        score: Float,
        category: ResultCategory = ResultCategory.APPS,
        sourceId: SourceId = SourceId.INSTALLED_APPS,
        launch: LaunchAction = LaunchAction.LaunchApp("com.example.$id"),
        snippet: String? = null,
        subtitle: String? = null,
        phase: SearchPhase = SearchPhase.LOCAL_INDEX,
        secondaryActions: ImmutableList<SecondaryAction> = persistentListOf(),
    ) = SearchResult(
        id = id,
        sourceId = sourceId,
        category = category,
        title = id,
        subtitle = subtitle,
        snippet = snippet,
        icon = IconRef.None,
        launch = launch,
        score = score,
        phase = phase,
        secondaryActions = secondaryActions,
    )

    @Test
    fun `empty input yields no sections`() {
        assertThat(merger.merge(emptyList())).isEmpty()
    }

    @Test
    fun `results are grouped by category in display order`() {
        val sections = merger.merge(
            listOf(
                result("file", 0.5f, ResultCategory.FILES, SourceId.DEVICE_FILES,
                    LaunchAction.ViewUri("content://1")),
                result("app", 0.5f),
            ),
        )
        assertThat(sections.map { it.category })
            .containsExactly(ResultCategory.APPS, ResultCategory.FILES).inOrder()
    }

    @Test
    fun `results within a section sort by score descending`() {
        val sections = merger.merge(
            listOf(result("low", 0.2f), result("high", 0.9f), result("mid", 0.5f)),
        )
        assertThat(sections.single().results.map { it.title })
            .containsExactly("high", "mid", "low").inOrder()
    }

    @Test
    fun `duplicates are collapsed on what tapping them does`() {
        // The same app found by both the instant pass and the index is one row
        // to the user, even though the two results have different ids.
        val fromInstant = result("Maps", 0.8f, phase = SearchPhase.INSTANT)
            .copy(id = "pkg/Activity")
        val fromIndex = result("Maps", 0.9f, phase = SearchPhase.LOCAL_INDEX)
            .copy(id = "different-id", snippet = "a snippet")

        val sections = merger.merge(listOf(fromInstant, fromIndex))
        assertThat(sections.single().results).hasSize(1)
    }

    @Test
    fun `the winning duplicate inherits metadata from the loser`() {
        val lean = result("Maps", 0.9f, phase = SearchPhase.INSTANT)
        val rich = result(
            "Maps", 0.3f,
            snippet = "snippet",
            subtitle = "subtitle",
            secondaryActions = persistentListOf(
                SecondaryAction("a", "Act", "copy", LaunchAction.CopyText("x")),
            ),
        )
        val merged = merger.merge(listOf(lean, rich)).single().results.single()

        // Higher score wins the row, but the metadata the instant pass could
        // not supply is taken from the duplicate rather than thrown away.
        assertThat(merged.score).isEqualTo(0.9f)
        assertThat(merged.snippet).isEqualTo("snippet")
        assertThat(merged.subtitle).isEqualTo("subtitle")
        assertThat(merged.secondaryActions).hasSize(1)
        // The earliest phase is reported: that is when the user actually saw it.
        assertThat(merged.phase).isEqualTo(SearchPhase.INSTANT)
    }

    @Test
    fun `a category cannot exceed its soft cap`() {
        val many = (1..30).map { result("app$it", 1f - it / 100f) }
        val sections = merger.merge(many)
        assertThat(sections.single().results).hasSize(ResultCategory.APPS.softCap)
        assertThat(sections.single().truncated).isTrue()
    }

    @Test
    fun `the web row is always last, whatever it scored`() {
        val sections = merger.merge(
            listOf(
                result(
                    "web", 99f, ResultCategory.WEB, SourceId.WEB,
                    LaunchAction.OpenUrl("https://example.com"),
                ),
                result("app", 0.1f),
            ),
        )
        assertThat(sections.last().category).isEqualTo(ResultCategory.WEB)
        assertThat(sections.first().category).isEqualTo(ResultCategory.APPS)
    }

    @Test
    fun `the total budget is respected across categories`() {
        val candidates = ResultCategory.entries
            .filter { it != ResultCategory.WEB }
            .flatMap { category ->
                (1..10).map {
                    result(
                        "$category$it", 0.5f, category, SourceId.DEVICE_FILES,
                        LaunchAction.ViewUri("content://$category/$it"),
                    )
                }
            }
        val total = merger.merge(candidates, maxTotal = 8).sumOf { it.results.size }
        assertThat(total).isAtMost(8)
    }

    @Test
    fun `the earlier categories get the budget first`() {
        val candidates = listOf(
            result("app", 0.1f, ResultCategory.APPS),
            result(
                "cloudfile", 0.99f, ResultCategory.CLOUD, SourceId.GOOGLE_DRIVE,
                LaunchAction.OpenUrl("https://drive.example/1"),
            ),
        )
        val sections = merger.merge(candidates, maxTotal = 1)
        // Category order is a prior, not a tiebreaker on score: with room for
        // one row, the app wins even though the Drive file scored higher.
        assertThat(sections.single().category).isEqualTo(ResultCategory.APPS)
    }

    @Test
    fun `merging is deterministic for the same input`() {
        val candidates = listOf(result("a", 0.5f), result("b", 0.5f), result("c", 0.5f))
        val first = merger.merge(candidates).single().results.map { it.title }
        val second = merger.merge(candidates).single().results.map { it.title }
        assertThat(first).isEqualTo(second)
    }
}
