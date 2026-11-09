package com.f3tch.feature.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.component.F3tchIconButton
import com.f3tch.core.designsystem.component.F3tchSearchField
import com.f3tch.core.designsystem.icon.AppIconLoader
import com.f3tch.core.model.SearchResult
import com.f3tch.core.search.SearchResults
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.withFrameNanos
import com.f3tch.sources.actions.QuickAction

/**
 * Search field plus results — the whole search surface, host-agnostic.
 *
 * Used by both the floating overlay and the in-app screen so the two can never
 * drift apart. The host supplies the chrome (a glass panel, or a Scaffold) and
 * the padding; this owns the field, the cursor and the list.
 *
 * ### The cursor lives here, not in the controller
 *
 * [TextFieldValue] carries both the text and the selection. The controller
 * only needs the text, and keeping the selection in composition means that a
 * programmatic change — accepting a suggestion, clearing the field — can put
 * the caret where it belongs without a round trip through a state flow, which
 * would land a frame late and visibly jump the caret.
 */
@Composable
fun SearchSurface(
    queryText: String,
    results: SearchResults,
    onQueryChange: (String) -> Unit,
    onResultClick: (SearchResult) -> Unit,
    onResultForget: ((SearchResult) -> Unit)? = null,
    /**
     * The quick-action catalogue, or null where the row is not customisable
     * (the in-app screen has no quick actions to customise).
     */
    quickActionCatalogue: List<QuickAction>? = null,
    serviceBound: Boolean = false,
    onQuickActionsChanged: ((List<String>) -> Unit)? = null,
    currentQuickActions: List<String> = emptyList(),
    onSubmit: () -> Unit,
    iconLoader: AppIconLoader?,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = true,
    /**
     * Changes every time the surface is shown afresh.
     *
     * The overlay's panel is composed once and kept, so a LaunchedEffect
     * keyed only on [autoFocus] fired on the very first open and never
     * again: every subsequent open left the field unfocused and the keyboard
     * down, which is most of them.
     */
    focusEpoch: Int = 0,
    listPadding: PaddingValues = PaddingValues(vertical = 6.dp),
    /** See [SearchPanel]: false inside the overlay, where the panel is the card. */
    grouped: Boolean = true,
) {
    var field by remember { mutableStateOf(TextFieldValue(queryText, TextRange(queryText.length))) }

    // The controller is the source of truth; if it is reset externally (the
    // overlay closing, say) the field follows. Guarded on text inequality so
    // ordinary typing does not fight the user for caret position.
    LaunchedEffect(queryText) {
        if (queryText != field.text) {
            field = TextFieldValue(queryText, TextRange(queryText.length))
        }
    }

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(autoFocus, focusEpoch) {
        if (!autoFocus) return@LaunchedEffect
        // One frame of slack: on the overlay the window is still being added
        // when this first runs, and a focus request against a view that is
        // not attached yet is dropped silently.
        withFrameNanos { }
        runCatching { focusRequester.requestFocus() }
        // Focus alone does not raise the keyboard reliably on every OEM, and
        // the whole point of opening a search overlay is to type.
        runCatching { keyboard?.show() }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Top,
    ) {
        // Which slot the user long-pressed, if any. Local to the surface: it
        // is a transient interaction, not state anything else needs to know.
        var replacing by remember { mutableStateOf<String?>(null) }

        F3tchSearchField(
            value = field,
            onValueChange = { next ->
                field = next
                if (next.text != queryText) onQueryChange(next.text)
            },
            onSubmit = onSubmit,
            focusRequester = focusRequester,
            modifier = Modifier.padding(horizontal = 10.dp),
            onClear = {
                field = TextFieldValue("")
                onQueryChange("")
            },
        )

        Spacer(Modifier.height(4.dp))

        // The picker takes over the body rather than opening a dialog. On an
        // overlay a dialog is a second window with its own focus and
        // dismissal rules, and a real chance of being stranded when the
        // service stops.
        val slot = replacing
        if (slot != null && quickActionCatalogue != null && onQuickActionsChanged != null) {
            QuickActionPicker(
                slotLabel = QuickAction.fromId(slot)?.label ?: slot,
                catalogue = quickActionCatalogue,
                inUse = currentQuickActions.toSet(),
                serviceBound = serviceBound,
                onCancel = { replacing = null },
                onPick = { picked ->
                    val current = currentQuickActions.ifEmpty {
                        QuickAction.DEFAULTS.map { it.id }
                    }
                    // Replace in place, and if the picked action already sat
                    // elsewhere on the row, swap the two rather than leaving
                    // a duplicate.
                    val existing = current.indexOf(picked.id)
                    val target = current.indexOf(slot)
                    if (target >= 0) {
                        val next = current.toMutableList()
                        if (existing >= 0) next[existing] = slot
                        next[target] = picked.id
                        onQuickActionsChanged(next)
                    }
                    replacing = null
                },
            )
            return@Column
        }

        SearchPanel(
            results = results,
            onResultClick = onResultClick,
            onResultForget = onResultForget,
            onCustomiseAction = onQuickActionsChanged?.let { { id -> replacing = id } },
            iconLoader = iconLoader,
            contentPadding = listPadding,
            grouped = grouped,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
