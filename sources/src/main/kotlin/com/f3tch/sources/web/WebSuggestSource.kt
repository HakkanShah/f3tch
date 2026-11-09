package com.f3tch.sources.web

import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.core.model.WebSearchEngine
import com.f3tch.sources.LiveSource
import com.f3tch.sources.SearchSource
import dagger.Lazy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Autocomplete from the user's chosen web engine.
 *
 * ### This is the one thing in f3tch that leaves the device
 *
 * Everything else is answered from the phone. A suggestions API, by its
 * nature, forwards what the user is typing to a third party *before* they
 * have decided to search the web with it — and they type things here meant
 * for their own files, their own messages and their own contacts.
 *
 * So it is off unless switched on, and the switch says plainly what it does.
 * [WebSearchSource] still supplies the local "search the web for this" row
 * whether or not this is on, so turning it off costs the user nothing except
 * the dropdown.
 *
 * ### Keeping it cheap
 *
 * Three guards, in order of how much they save:
 *
 *  * **Only on the remote wave.** The pipeline runs this ~260ms after the
 *    last keystroke, so a word typed at speed makes one request, not seven.
 *  * **A prefix cache.** Completions for "inv" answer "invo" and "invoi"
 *    immediately while a fresh request is in flight, because an engine's
 *    suggestions for a longer prefix are nearly always a subset.
 *  * **A floor on length.** One or two characters match most of the web and
 *    the answers are noise.
 */
@Singleton
class WebSuggestSource @Inject constructor(
    private val settings: SettingsRepository,
    private val clientProvider: Lazy<OkHttpClient>,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
) : SearchSource, LiveSource {

    override val id: SourceId = SourceId.WEB_SUGGEST

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport = SyncReport.skipped(id, "Suggestions are fetched live, never stored")

    private val cache = object : LinkedHashMap<String, List<String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<String>>) = size > CACHE_SIZE
    }
    private val lock = Any()

    override fun liveResults(query: SearchQuery): Flow<List<SearchResult>> = flow {
        val current = settings.settings.first()
        val term = query.raw.trim()
        if (!current.webSuggestionsEnabled ||
            !current.webFallbackEnabled ||
            !query.filters.allows(SourceId.WEB) ||
            term.length < MIN_LENGTH
        ) {
            emit(emptyList())
            return@flow
        }

        cached(term)?.let { emit(rows(it, current.webSearchEngine)) }

        val fetched = withContext(ioDispatcher) { fetch(term, current.webSearchEngine) }
        if (fetched != null) {
            synchronized(lock) { cache[key(term)] = fetched }
            emit(rows(fetched, current.webSearchEngine))
        }
    }

    /**
     * A shorter prefix's answers, filtered to what still matches.
     *
     * Not a correctness shortcut: it is what stops the list going blank
     * between keystrokes while the next request is in flight, which is the
     * difference between a dropdown that feels instant and one that flickers.
     */
    private fun cached(term: String): List<String>? {
        val k = key(term)
        synchronized(lock) {
            cache[k]?.let { return it }
            for (len in k.length - 1 downTo MIN_LENGTH) {
                val hit = cache[k.substring(0, len)] ?: continue
                val narrowed = hit.filter { it.lowercase().startsWith(k) }
                if (narrowed.isNotEmpty()) return narrowed
            }
        }
        return null
    }

    private fun fetch(term: String, engine: WebSearchEngine): List<String>? = runCatching {
        val request = Request.Builder()
            .url(engine.suggestUrlFor(term))
            .header("Accept", "application/json")
            .build()
        clientProvider.get().newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            SuggestResponse.parse(response.body?.string().orEmpty(), MAX_SUGGESTIONS)
        }
    }.onFailure { F3tchLog.w(TAG, "suggest request failed", it) }.getOrNull()

    private fun rows(suggestions: List<String>, engine: WebSearchEngine): List<SearchResult> =
        suggestions.mapIndexed { index, suggestion ->
            SearchResult(
                id = "suggest:$suggestion",
                sourceId = SourceId.WEB_SUGGEST,
                category = ResultCategory.WEB,
                title = suggestion,
                subtitle = null,
                icon = IconRef.Builtin("suggest"),
                launch = LaunchAction.OpenUrl(engine.urlFor(suggestion)),
                sensitivity = Sensitivity.PUBLIC,
                // Below anything found on the device, and ranked in the order
                // the engine returned: it knows more about what is popular
                // than a re-sort here could.
                score = SUGGEST_BASE - index * 0.001f,
            )
        }

    private fun key(term: String) = term.lowercase()

    private companion object {
        const val TAG = "WebSuggest"
        const val MIN_LENGTH = 3
        const val MAX_SUGGESTIONS = 6
        const val CACHE_SIZE = 48

        /**
         * Deliberately tiny. A suggestion is a guess about the web; anything
         * the user actually has on their phone outranks all of them.
         */
        const val SUGGEST_BASE = 0.02f
    }
}
