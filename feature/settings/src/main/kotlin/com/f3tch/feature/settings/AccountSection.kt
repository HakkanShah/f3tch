package com.f3tch.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f3tch.core.designsystem.component.F3tchChip
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import com.f3tch.core.designsystem.theme.F3tchRadius
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.model.GmailIndexDepth

/**
 * Google account card: connect, per-source switches, Gmail depth.
 *
 * The Gmail depth control deserves its placement. Choosing "also index message
 * previews" widens the OAuth scope from `gmail.metadata` (under which Google
 * will not return bodies at all) to `gmail.readonly`. That is a materially
 * different grant, so it is a visible choice with its consequence stated,
 * rather than a hidden default.
 */
@Composable
fun AccountSection(
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val authLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result -> viewModel.onAuthorizationResult(result.data) }

    Box(modifier.padding(horizontal = 16.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("Google account", style = F3tchTextStyles.ResultTitle)
                Text(
                    text = when {
                        !state.configured ->
                            "No OAuth client id in this build. See docs/SETUP.md to add one."
                        state.needsReconnect ->
                            "Reconnect to grant access to the sources you turned on"
                        state.connected -> state.connectedEmail ?: "Connected"
                        else -> "Not connected"
                    },
                    style = F3tchTextStyles.ResultMeta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (state.configured) {
                    Spacer(Modifier.height(10.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Google Drive", style = F3tchTextStyles.ResultTitle)
                            Text(
                                "File names and folders. f3tch never downloads file contents.",
                                style = F3tchTextStyles.ResultMeta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.driveEnabled,
                            onCheckedChange = viewModel::setDriveEnabled,
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Gmail", style = F3tchTextStyles.ResultTitle)
                            Text(
                                "Subjects, senders and dates from the last 180 days.",
                                style = F3tchTextStyles.ResultMeta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.gmailEnabled,
                            onCheckedChange = viewModel::setGmailEnabled,
                        )
                    }

                    if (state.gmailEnabled) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GmailIndexDepth.entries.forEach { depth ->
                                F3tchChip(
                                    label = depth.displayName,
                                    selected = depth == state.gmailDepth,
                                    onClick = { viewModel.setGmailDepth(depth) },
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = when (state.gmailDepth) {
                                GmailIndexDepth.METADATA_ONLY ->
                                    "Google will not send message text to f3tch at all " +
                                        "under this permission."
                                GmailIndexDepth.WITH_SNIPPETS ->
                                    "Needs broader Gmail access so previews can be indexed. " +
                                        "Previews are stored on this device only."
                            },
                            style = F3tchTextStyles.ResultMeta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                viewModel.connectIntent(state)?.let(authLauncher::launch)
                            },
                            enabled = state.driveEnabled || state.gmailEnabled,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                if (state.connected && !state.needsReconnect) {
                                    "Re-authorise"
                                } else {
                                    "Connect"
                                },
                            )
                        }
                        if (state.connected) {
                            TextButton(onClick = viewModel::disconnect) {
                                Text("Disconnect")
                            }
                        }
                    }

                    if (state.connected) {
                        TextButton(onClick = viewModel::syncCloudNow) {
                            Text("Sync Drive and Gmail now")
                        }
                    }

                    if (!state.driveEnabled && !state.gmailEnabled) {
                        Text(
                            "Turn on a source above first — f3tch only asks Google for " +
                                "permissions it is going to use.",
                            style = F3tchTextStyles.ResultMeta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
