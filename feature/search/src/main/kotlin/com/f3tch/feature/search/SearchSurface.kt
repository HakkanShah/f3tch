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

        SearchPanel(
            results = results,
            onResultClick = onResultClick,
            onResultForget = onResultForget,
            iconLoader = iconLoader,
            contentPadding = listPadding,
            grouped = grouped,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
