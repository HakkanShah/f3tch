package com.f3tch.feature.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.component.F3tchIconTileItem
import com.f3tch.core.designsystem.component.F3tchIconTileRow
import com.f3tch.core.designsystem.component.F3tchResultRow
import com.f3tch.core.designsystem.component.F3tchSectionHeader
import com.f3tch.core.designsystem.icon.AppIconLoader
import com.f3tch.core.designsystem.icon.F3tchIcons
import com.f3tch.core.designsystem.icon.rememberIconBitmap
import com.f3tch.core.designsystem.theme.F3tchMotion
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchResult
import com.f3tch.core.search.SectionLayout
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
    /**
     * Long-press on a row. Null disables it. Used by the zero state to let a
     * recent be forgotten without opening a menu for a one-item menu.
     */
    onResultForget: ((SearchResult) -> Unit)? = null,
    /** Long-press on a quick-action tile, carrying that tile's action id. */
    onCustomiseAction: ((String) -> Unit)? = null,
    iconLoader: AppIconLoader?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(vertical = 6.dp),
    emptyMessage: String = "No matches on this device",
    /**
     * Whether each category gets its own card.
     *
     * True in the app, where rows would otherwise float on the page. False in
     * the overlay, where the glass panel is already the container — nesting a
     * card inside it produces a box in a box and twice as many edges as the
     * eye needs.
     */
    grouped: Boolean = true,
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
    val forgetHandler by rememberUpdatedState(onResultForget)
    val customiseHandler by rememberUpdatedState(onCustomiseAction)

    CompositionLocalProvider(
        LocalResultHandlers provides { result -> handler(result) },
        LocalForgetHandler provides forgetHandler,
        LocalCustomiseHandler provides customiseHandler,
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
                    // Flush. Rows carry their own height and headers supply the
            // grouping; an extra gap between every row made the list read as
            // a scatter of cards rather than one scannable column.
            verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    panelSections(rows, grouped)
                }
            }
        }
    }
}

/**
 * One list item per category: the header, then a bordered card holding that
 * category's rows.
 *
 * ### Why a card per section rather than a flat list of rows
 *
 * Flat rows on a near-black page have nothing to sit on, and the list read as
 * a scatter of floating text. Grouping each category into the same bordered
 * card the settings screen uses makes the two surfaces one product rather
 * than two unrelated screens.
 *
 * ### Why this is still fine for laziness
 *
 * A section is now composed as a unit rather than row by row, which gives up
 * per-row recycling. That is acceptable precisely because the merger caps the
 * whole result set at 24 rows across all categories — there is never enough
 * content for recycling to matter, and the alternative (drawing per-row
 * backgrounds with position-dependent corner rounding) is a lot of machinery
 * for a list that fits on two screens.
 */
private fun LazyListScope.panelSections(sections: List<PanelSection>, grouped: Boolean) {
    sections.forEach { section ->
        item(key = "s:${section.label}", contentType = SECTION_TYPE) {
            Column(Modifier.padding(bottom = if (grouped) 10.dp else 2.dp)) {
                F3tchSectionHeader(
                    label = section.label,
                    trailingLabel = section.trailing,
                    tint = F3tchIcons.tintFor(section.category),
                )
                when {
                    section.layout == SectionLayout.TILES -> F3tchIconTileRow {
                        items(
                            items = section.results,
                            key = { "tile:" + it.sourceId.key + ":" + it.id },
                        ) { TileBinding(it) }
                    }

                    grouped -> SectionCard {
                        section.results.forEach { ResultRowBinding(it) }
                    }

                    // No extra inset here. The row already carries the inset
                    // the section header uses; adding to it put every icon 4dp
                    // right of the label naming it.
                    else -> Column {
                        section.results.forEach { ResultRowBinding(it) }
                    }
                }
            }
        }
    }
}

/** The same bordered container the settings groups use. */
@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), shape)
            .padding(vertical = 4.dp),
    ) {
        content()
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
        // Only sources with real body text may quote a snippet; for the
        // rest AppSearch snippets whichever property matched, which is the
        // normalised keyword list and reads as nonsense.
        subtitle = if (result.sourceId.hasBodyText) {
            result.snippet ?: result.subtitle
        } else {
            result.subtitle
        },
        fallbackIcon = when (val icon = result.icon) {
            is IconRef.Builtin -> F3tchIcons.forName(icon.name)
            else -> F3tchIcons.forCategory(result.category)
        },
        fallbackTint = F3tchIcons.tintFor(result.category),
        iconBitmap = bitmap,
        monogram = (result.icon as? IconRef.Monogram)?.text,
        onClick = { handler(result) },
        onLongClick = LocalForgetHandler.current?.let { forget -> { forget(result) } },
        trailing = result.reason?.let { reason ->
            {
                Text(
                    text = reason,
                    style = F3tchTextStyles.ResultMeta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = REASON_ALPHA),
                    maxLines = 1,
                )
            }
        },
    )
}

/** Bridges a [SearchResult] to a "Most used" tile. */
@Composable
private fun TileBinding(result: SearchResult) {
    val handler = LocalResultHandlers.current
    val loader = LocalIconLoader.current
    val bitmap by rememberIconBitmap(result.icon, loader)

    F3tchIconTileItem(
        label = result.title,
        iconBitmap = bitmap,
        fallbackIcon = when (val icon = result.icon) {
            is IconRef.Builtin -> F3tchIcons.forName(icon.name)
            else -> F3tchIcons.forCategory(result.category)
        },
        fallbackTint = F3tchIcons.tintFor(result.category),
        onClick = { handler(result) },
        // Quick actions only: long-pressing an app tile has no meaning, and
        // offering one that does nothing is worse than offering none.
        onLongClick = LocalCustomiseHandler.current
            ?.takeIf { result.category == ResultCategory.ACTIONS }
            ?.let { customise -> { customise(result.id) } },
    )
}

/**
 * The reason sits well behind the title it annotates. At full strength it
 * competed with the result for attention, which is backwards: it is there to
 * be glanced at only when the user wonders why a row is on screen.
 */
private const val REASON_ALPHA = 0.55f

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

/** One rendered category. */
@Immutable
private data class PanelSection(
    val label: String,
    val trailing: String?,
    val category: ResultCategory,
    val layout: SectionLayout,
    val results: List<SearchResult>,
)

private fun SearchResults.toRows(): List<PanelSection> =
    sections.mapNotNull { section ->
        if (section.results.isEmpty()) {
            null
        } else {
            PanelSection(
                // The zero state names its own groups ("Most used", "Recent");
                // everything else is named by its category.
                label = section.label ?: section.category.displayName,
                // The count earns its place when there is more than one row;
                // "Apps 1" above a single app is just a number to read past.
                // Only when rows were dropped. A count above rows the user
                // can already see and count is a number to read past.
                trailing = if (section.truncated) "more" else null,
                category = section.category,
                layout = section.layout,
                results = section.results,
            )
        }
    }

private const val SECTION_TYPE = "section"

/**
 * Click handling and the icon loader travel by composition local.
 *
 * Passing them as parameters would make every row's parameter list change
 * identity whenever the enclosing lambda is recreated, defeating skipping. A
 * composition local is read at the leaf and is stable across the list rebuild.
 */
val LocalResultHandlers = staticCompositionLocalOf<(SearchResult) -> Unit> { {} }
val LocalIconLoader = staticCompositionLocalOf<AppIconLoader?> { null }

/**
 * Long-press handler for a row, or null where forgetting makes no sense —
 * a web suggestion or a live result was never remembered in the first place.
 */
private val LocalForgetHandler =
    staticCompositionLocalOf<((SearchResult) -> Unit)?> { null }

/** Long-press on a quick-action tile. Null where the row is not customisable. */
private val LocalCustomiseHandler =
    staticCompositionLocalOf<((String) -> Unit)?> { null }
