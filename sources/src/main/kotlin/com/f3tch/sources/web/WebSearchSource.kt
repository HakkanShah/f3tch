package com.f3tch.sources.web

import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.sources.LiveSource
import com.f3tch.sources.SearchSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The web fallback.
 *
 * ### It makes no network call
 *
 * This is the important property. A "search suggestions" API would mean
 * f3tch forwarding every keystroke the user types — including the ones meant
 * for their own files and contacts — to a third party, for the benefit of a
 * dropdown. So the fallback is a single local row that hands the finished
 * query to the user's chosen engine *when they tap it*. Nothing leaves the
 * device until that tap.
 *
 * That also makes it free and instantly available, which is why it can be
 * emitted in the same frame as the keystroke.
 */
@Singleton
class WebSearchSource @Inject constructor(
    private val settings: SettingsRepository,
) : SearchSource, LiveSource {

    override val id: SourceId = SourceId.WEB

    /** Nothing to index: the web is not enumerable. */
    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport = SyncReport.skipped(id, "The web fallback is resolved live, not indexed")

    override fun liveResults(query: SearchQuery): Flow<List<SearchResult>> =
        settings.settings.map { current ->
            when {
                query.isBlank -> emptyList()
                !current.webFallbackEnabled -> emptyList()
                !query.filters.allows(SourceId.WEB) -> emptyList()
                else -> listOf(row(query, current.webSearchEngine.displayName, current.webSearchEngine.urlFor(query.raw)))
            }
        }

    /** Synchronous variant for the instant phase, when settings are in hand. */
    fun row(query: SearchQuery, engineName: String, url: String): SearchResult = SearchResult(
        id = "web:${query.raw}",
        sourceId = SourceId.WEB,
        category = ResultCategory.WEB,
        title = query.raw,
        subtitle = "Search on $engineName",
        icon = IconRef.Builtin("web"),
        launch = LaunchAction.OpenUrl(url),
        sensitivity = Sensitivity.PUBLIC,
        // Fixed and low: the web row is a terminal fallback and must never
        // outrank something the user actually has on their device. The
        // aggregator pins it last regardless, but a sane score keeps it from
        // polluting any future "best result" logic.
        score = 0.01f,
        phase = SearchPhase.FALLBACK,
    )
}
