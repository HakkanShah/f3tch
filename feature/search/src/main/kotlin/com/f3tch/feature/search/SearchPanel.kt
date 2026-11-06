package com.f3tch.feature.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.component.F3tchResultRow
import com.f3tch.core.designsystem.component.F3tchSectionHeader
import com.f3tch.core.designsystem.icon.AppIconLoader
import com.f3tch.core.designsystem.icon.F3tchIcons
import com.f3tch.core.designsystem.icon.rememberIconBitmap
import com.f3tch.core.designsystem.theme.F3tchMotion
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.SearchResult
import com.f3tch.core.search.SearchResults

/**
 * The scrollable result list.
 *
 * ### The things that keep this smooth
 *
 * **Stable keys.** Every row is keyed on `sourceId:id`. Without that, Compose
 * re-uses slots positionally and a result list that reshuffles on each
 * keystroke — which is exactly what happens here — throws away and rebuilds
 * every row's state and icon. With keys, a row that merely moved is moved.
 *
 * **Fixed row heights.** Both the row and the section header have known
 * heights, so `LazyColumn` never has to measure an item to know where the next
 * one goes, and scroll position stays stable as later waves add results
 * underneath.
 *
 * **No crossfade between waves.** Results arrive in up to three waves
 * (instant, index, remote). Animating the swap would mean the list is
 * mid-transition exactly when the user is reading it. Instead rows appear
 * immediately and only the *container* reacts, via a subtle opacity settle
 * while more results are pending.
 */
@Composable
fun SearchPanel(
    results: SearchResults,
    onResultClick: (SearchResult) -> Unit,
    iconLoader: AppIconLoader?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(vertical = 6.dp),
    emptyMessage: String = "No matches on this device",
) {
    val listState = rememberLazyListState()

    // Flattened once per emission rather than inside the list builder, so the
    // lambda that LazyColumn re-invokes on every scroll frame does no work.
    val rows = remember(results) { results.toRows() }

    // While later waves are pending the list sits at slightly reduced opacity.
    // It reads as "still looking" without a spinner stealing attention, and it
    // is a draw-phase-only change.
    val settleAlpha by animateFloatAsState(
        targetValue = if (results.settling && results.isEmpty) 0.55f else 1f,
        animationSpec = F3tchMotion.Content,
        label = "settle",
    )

    // rememberUpdatedState so the local keeps a stable identity across
    // recompositions while still calling the newest lambda.
    val handler by rememberUpdatedState(onResultClick)

    CompositionLocalProvider(
        LocalResultHandlers provides { result -> handler(result) },
        LocalIconLoader provides iconLoader,
    ) {
        Box(modifier = modifier.graphicsLayer { alpha = settleAlpha }) {
            if (rows.isEmpty() && !results.settling) {
                EmptyState(
                    message = if (results.query.isBlank) "Start typing to search" else emptyMessage,
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    panelRows(rows)
                }
            }
        }
    }
}

/** Builds the list content from pre-flattened rows. */
private fun LazyListScope.panelRows(rows: List<PanelRow>) {
    rows.forEach { row ->
        when (row) {
            is PanelRow.Header -> item(key = "h:${row.label}", contentType = HEADER_TYPE) {
                F3tchSectionHeader(label = row.label, trailingLabel = row.trailing)
            }

            is PanelRow.Result -> item(key = row.key, contentType = RESULT_TYPE) {
                ResultRowBinding(row.result)
            }
        }
    }
}

/**
 * Bridges a [SearchResult] to the design-system row, resolving the icon.
 *
 * Split out so the icon lookup's recomposition is scoped to one row rather
 * than invalidating the list builder.
 */
@Composable
private fun ResultRowBinding(result: SearchResult) {
    val handler = LocalResultHandlers.current
    val loader = LocalIconLoader.current
    val bitmap by rememberIconBitmap(result.icon, loader)

    F3tchResultRow(
        title = result.title,
        subtitle = result.snippet ?: result.subtitle,
        fallbackIcon = when (val icon = result.icon) {
            is IconRef.Builtin -> F3tchIcons.forName(icon.name)
            else -> F3tchIcons.forCategory(result.category)
        },
        iconBitmap = bitmap,
        monogram = (result.icon as? IconRef.Monogram)?.text,
        onClick = { handler(result) },
    )
}

@Composable
private fun EmptyState(message: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = F3tchTextStyles.ResultMeta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(2.dp))
    }
}

/**
 * A flattened list entry.
 *
 * Headers and results are interleaved in one list rather than nested, because
 * `LazyColumn` can only lazily measure a flat list — a nested `Column` per
 * section would compose every row in every section eagerly.
 */
@Immutable
private sealed interface PanelRow {
    data class Header(val label: String, val trailing: String?) : PanelRow
    data class Result(val key: String, val result: SearchResult) : PanelRow
}

private fun SearchResults.toRows(): List<PanelRow> {
    if (sections.isEmpty()) return emptyList()
    val out = ArrayList<PanelRow>(totalCount + sections.size)
    for (section in sections) {
        if (section.results.isEmpty()) continue
        out += PanelRow.Header(
            label = section.category.displayName,
            trailing = if (section.truncated) "more" else null,
        )
        for (result in section.results) {
            out += PanelRow.Result("${result.sourceId.key}:${result.id}", result)
        }
    }
    return out
}

private const val HEADER_TYPE = "header"
private const val RESULT_TYPE = "result"

/**
 * Click handling and the icon loader travel by composition local.
 *
 * Passing them as parameters would make every row's parameter list change
 * identity whenever the enclosing lambda is recreated, defeating skipping. A
 * composition local is read at the leaf and is stable across the list rebuild.
 */
val LocalResultHandlers = staticCompositionLocalOf<(SearchResult) -> Unit> { {} }
val LocalIconLoader = staticCompositionLocalOf<AppIconLoader?> { null }
