package com.f3tch.feature.search

import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.SearchResult
import com.f3tch.core.search.SearchResults
import com.f3tch.core.search.UnifiedSearch
import com.f3tch.feature.search.launch.ResultLauncher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.database.dao.SearchHistoryDao

/**
 * The search state holder, shared by the overlay and the in-app screen.
 *
 * ### Why this is not a ViewModel
 *
 * The overlay lives in a `Service`, not an `Activity` or `Fragment`. Hilt's
 * `@HiltViewModel` injection is wired to those, and bolting a
 * `ViewModelStoreOwner` plus `HiltViewModelFactory` onto a service to get one
 * is a lot of machinery for no benefit. A plain class that takes the scope it
 * should run in works in both hosts, is trivially testable, and makes the
 * lifetime explicit at the call site.
 *
 * The in-app screen wraps one of these in a real ViewModel (see
 * `SearchViewModel`) so configuration changes behave normally there.
 */
class SearchController(
    private val unifiedSearch: UnifiedSearch,
    private val launcher: ResultLauncher,
    private val settings: SettingsRepository,
    private val history: SearchHistoryDao,
    private val time: TimeSource,
    private val scope: CoroutineScope,
) {
    private val rawQuery = MutableStateFlow("")

    /** Exactly what the user has typed. The UI owns cursor state. */
    val query: StateFlow<String> = rawQuery.asStateFlow()

    val results: StateFlow<SearchResults> =
        unifiedSearch.observe(rawQuery)
            .stateIn(
                scope = scope,
                // Keeps the pipeline (and the warm AppSearch session) alive
                // briefly after the overlay closes, so reopening it within a
                // few seconds is instant rather than cold.
                started = SharingStarted.WhileSubscribed(RETAIN_MILLIS),
                initialValue = SearchResults.empty(),
            )

    fun onQueryChange(text: String) {
        rawQuery.value = text
    }

    fun clear() {
        rawQuery.value = ""
    }

    /**
     * Opens [result] and records the interaction.
     *
     * The launch happens first and synchronously: the user tapped, and the app
     * must come up without waiting on a database write. Recording is
     * fire-and-forget on the shared scope, so a slow write cannot delay the
     * transition.
     *
     * @return true when something was launched.
     */
    fun open(result: SearchResult): Boolean {
        val launched = launcher.launch(result.launch)
        if (!launched) {
            F3tchLog.w(TAG, "could not launch ${result.sourceId.key}:${result.id}")
            return false
        }
        scope.launch {
            runCatching { unifiedSearch.recordOpen(result) }
                .onFailure { F3tchLog.w(TAG, "recordOpen failed", it) }
            recordSearch()
        }
        return true
    }

    /**
     * Forgets a result, removing it from recents and from the most-used
     * ranking.
     *
     * The thing itself is untouched — this only drops what f3tch remembers
     * about having opened it. Opening it again puts it back, which is why it
     * does not ask for confirmation: nothing is destroyed.
     */
    fun forget(result: SearchResult) {
        scope.launch {
            runCatching { unifiedSearch.forget(result) }
                .onFailure { F3tchLog.w(TAG, "forget failed", it) }
        }
    }

    /** Runs a secondary action without recording it as an open of the row. */
    fun run(action: LaunchAction): Boolean = launcher.launch(action)

    /** Hands the current query to the configured web engine. */
    fun submitToWeb() {
        val text = rawQuery.value
        if (text.isBlank()) return
        scope.launch {
            val engine = runCatching { settingsSnapshot() }.getOrNull() ?: return@launch
            launcher.launch(LaunchAction.OpenUrl(engine.urlFor(text)))
            recordSearch()
        }
    }

    /**
     * Records the current query as a search the user ran.
     *
     * Called when they act on it — open a result or submit to the web — and
     * never as they type. Recording keystrokes would fill the history with
     * every prefix of every word and bury the handful of things they
     * actually looked for.
     */
    private suspend fun recordSearch() {
        val raw = rawQuery.value.trim()
        if (raw.length < MIN_HISTORY_LENGTH) return
        val normalized = TextNormalizer.normalize(raw)
        if (normalized.isBlank()) return
        runCatching {
            history.record(
                normalized = normalized,
                raw = raw,
                atMillis = time.nowMillis(),
                resultCount = results.value.totalCount,
            )
            history.prune(HISTORY_KEEP)
        }.onFailure { F3tchLog.w(TAG, "could not record search", it) }
    }

    private suspend fun settingsSnapshot() = settings.settings.first().webSearchEngine

    private companion object {
        const val TAG = "SearchController"
        const val RETAIN_MILLIS = 5_000L

        /** One or two characters is a keystroke on the way somewhere, not a search. */
        const val MIN_HISTORY_LENGTH = 2
        const val HISTORY_KEEP = 200
    }
}

/**
 * Builds [SearchController]s bound to a caller-supplied scope.
 *
 * A factory rather than assisted injection: the only varying parameter is the
 * scope, and a one-method factory is less indirection than an
 * `@AssistedFactory` for the same result.
 */
@Singleton
class SearchControllerFactory @Inject constructor(
    private val unifiedSearch: UnifiedSearch,
    private val launcher: ResultLauncher,
    private val settings: SettingsRepository,
    private val history: SearchHistoryDao,
    private val time: TimeSource,
    @Dispatcher(F3tchDispatcher.DEFAULT) private val dispatcher: CoroutineDispatcher,
) {
    fun create(scope: CoroutineScope): SearchController =
        SearchController(unifiedSearch, launcher, settings, history, time, scope)

    val searchDispatcher: CoroutineDispatcher get() = dispatcher
}
