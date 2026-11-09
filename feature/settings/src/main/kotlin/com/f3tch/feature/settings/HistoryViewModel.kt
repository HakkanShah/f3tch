package com.f3tch.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f3tch.core.common.time.RelativeTime
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.database.dao.SearchHistoryDao
import com.f3tch.core.database.entity.SearchHistoryEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val history: SearchHistoryDao,
    private val time: TimeSource,
) : ViewModel() {

    val uiState: StateFlow<HistoryUiState> =
        history.observeRecent(LIMIT)
            .map { rows -> HistoryUiState(rows.map { it.toUi(time.nowMillis()) }) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = HistoryUiState(emptyList()),
            )

    fun remove(normalized: String) {
        viewModelScope.launch { history.delete(normalized) }
    }

    fun clearAll() {
        viewModelScope.launch { history.clear() }
    }

    private companion object {
        const val LIMIT = 100
    }
}

data class HistoryUiState(val entries: List<HistoryEntry>)

data class HistoryEntry(
    val normalized: String,
    val raw: String,
    val ago: String?,
    val runCount: Int,
    val resultCount: Int,
) {
    /**
     * "2h ago · 7 results", or the part of it that is known.
     *
     * A search that found nothing says so: it is the most useful thing the
     * row can tell you, because repeating it is probably not worth a tap.
     */
    fun describe(): String = buildList {
        ago?.let(::add)
        if (runCount > 1) add("${runCount}×")
        add(if (resultCount == 0) "no results" else "$resultCount results")
    }.joinToString(" · ")
}

private fun SearchHistoryEntity.toUi(now: Long) = HistoryEntry(
    normalized = normalized,
    raw = raw,
    ago = RelativeTime.shortAgo(lastRunAtMillis, now),
    runCount = runCount,
    resultCount = resultCount,
)
