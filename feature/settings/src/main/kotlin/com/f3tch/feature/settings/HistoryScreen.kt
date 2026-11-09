package com.f3tch.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f3tch.core.designsystem.component.F3tchSectionHeader
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.designsystem.theme.F3tchTints

/**
 * What the user has looked for before.
 *
 * ### Why this is worth a tab
 *
 * The same handful of searches come back constantly — a project name, a
 * client, a recurring document. Retyping them is the single most repeated
 * action in a search tool, and tapping one here runs it again.
 *
 * ### Why it only lists searches, not everything opened
 *
 * Recently opened things are already the overlay's zero state, where they are
 * one gesture away from anywhere. Repeating them here would make the tab a
 * second, worse copy of a list the user sees far more often.
 */
@Composable
fun HistoryScreen(
    onRunSearch: (String) -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
    contentPadding: PaddingValues = PaddingValues(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (state.entries.isEmpty()) {
        EmptyHistory(contentPadding)
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "header") {
            Row(
                Modifier.fillMaxWidth().padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    F3tchSectionHeader(
                        label = "Recent searches",
                        trailingLabel = "${state.entries.size}",
                        tint = F3tchTints.Amber,
                    )
                }
                TextButton(onClick = viewModel::clearAll) {
                    Text("Clear all", style = F3tchTextStyles.ResultMeta)
                }
            }
        }

        items(state.entries, key = { it.normalized }) { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 12.dp),
                ) {
                    Text(
                        text = entry.raw,
                        style = F3tchTextStyles.ResultTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entry.describe(),
                        style = F3tchTextStyles.ResultMeta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Removing one entry, not just the lot: a single search can be
                // the one thing someone wants gone from a shared phone.
                IconButton(onClick = { viewModel.remove(entry.normalized) }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Remove ${entry.raw} from history",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyHistory(contentPadding: PaddingValues) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "Searches you run show up here",
            style = F3tchTextStyles.ResultTitle,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "A search is saved when you open one of its results, not while you type.",
            style = F3tchTextStyles.ResultMeta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
