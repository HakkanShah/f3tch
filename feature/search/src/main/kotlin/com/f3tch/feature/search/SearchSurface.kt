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
    onSubmit: () -> Unit,
    iconLoader: AppIconLoader?,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = true,
    listPadding: PaddingValues = PaddingValues(vertical = 6.dp),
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
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            runCatching { focusRequester.requestFocus() }
        }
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
            trailing = if (field.text.isNotEmpty()) {
                {
                    F3tchIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        onClick = {
                            field = TextFieldValue("")
                            onQueryChange("")
                        },
                    )
                }
            } else {
                null
            },
        )

        Spacer(Modifier.height(4.dp))

        SearchPanel(
            results = results,
            onResultClick = onResultClick,
            iconLoader = iconLoader,
            contentPadding = listPadding,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
