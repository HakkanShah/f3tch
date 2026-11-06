package com.f3tch.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f3tch.R
import com.f3tch.core.designsystem.component.F3tchSectionHeader
import com.f3tch.core.designsystem.glass.GlassElement
import com.f3tch.core.designsystem.theme.F3tchRadius
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.model.BatteryProfile
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.WebSearchEngine
import com.f3tch.feature.overlay.OverlayService
import com.f3tch.feature.settings.AccountSection
import com.f3tch.feature.search.SearchSurface

/**
 * The in-app home: search, the overlay switch, source toggles, and the
 * privacy controls.
 *
 * Deliberately one scrolling screen rather than a navigation graph. Everything
 * here is a switch or a status line, and burying per-source controls behind
 * navigation would hide exactly the information — what is indexed, how much of
 * it, when it last ran — that makes an indexer trustworthy.
 */
@Composable
fun HomeScreen(
    onOpenInAppIndexing: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val results by viewModel.controller.results.collectAsStateWithLifecycle()
    val queryText by viewModel.controller.query.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var pendingPermissionSources by remember { mutableStateOf<Set<SourceId>>(emptySet()) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        // Index immediately for whatever was actually granted. Partial grants
        // are normal on API 34+ (the user can allow photos but not audio), so
        // this reacts to the result rather than assuming all-or-nothing.
        if (granted.values.any { it }) {
            viewModel.onPermissionsGranted(pendingPermissionSources)
        }
        pendingPermissionSources = emptySet()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(WindowInsets.statusBars.asPaddingValues())
            .padding(bottom = 24.dp),
    ) {
        Spacer(Modifier.height(12.dp))

        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 22.dp),
        )
        Text(
            text = "Search everything on this device",
            style = F3tchTextStyles.ResultMeta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 2.dp),
        )

        Spacer(Modifier.height(14.dp))

        SearchSurface(
            queryText = queryText,
            results = results,
            onQueryChange = viewModel.controller::onQueryChange,
            onResultClick = { viewModel.controller.open(it) },
            onSubmit = viewModel.controller::submitToWeb,
            iconLoader = viewModel.iconLoader,
            autoFocus = false,
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        Spacer(Modifier.height(18.dp))

        OverlayCard(
            overlayEnabled = state.settings.overlayEnabled,
            glassEnabled = state.settings.glassEnabled,
            onOverlayToggle = { enable ->
                viewModel.setOverlayEnabled(enable)
                if (enable) {
                    if (Settings.canDrawOverlays(context)) {
                        OverlayService.start(context)
                    } else {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.fromParts("package", context.packageName, null),
                            ),
                        )
                    }
                } else {
                    OverlayService.stop(context)
                }
            },
            onGlassToggle = viewModel::setGlassEnabled,
            hideFromCapture = state.settings.hidePanelFromCapture,
            onHideFromCaptureToggle = viewModel::setHidePanelFromCapture,
        )

        Spacer(Modifier.height(18.dp))
        F3tchSectionHeader(label = "What f3tch indexes", modifier = Modifier.padding(horizontal = 10.dp))

        SourceId.indexed.forEach { sourceId ->
            if (sourceId == SourceId.GOOGLE_DRIVE || sourceId == SourceId.GMAIL) {
                // Both live in the account card, which owns the OAuth grant.
                return@forEach
            }
            if (sourceId == SourceId.IN_APP_CONTENT) {
                InAppContentRow(
                    active = state.settings.inAppIndexingActive,
                    allowlistSize = state.settings.inAppAllowlist.size,
                    onClick = onOpenInAppIndexing,
                )
                return@forEach
            }
            SourceRow(
                sourceId = sourceId,
                enabled = state.settings.isEnabled(sourceId),
                status = state.sourceStatus[sourceId.key],
                onToggle = { enable ->
                    viewModel.setSourceEnabled(sourceId, enable)
                    if (enable) {
                        val needed = permissionsFor(sourceId)
                        if (needed.isNotEmpty()) {
                            pendingPermissionSources = setOf(sourceId)
                            permissionLauncher.launch(needed.toTypedArray())
                        }
                    }
                },
            )
        }

        Spacer(Modifier.height(18.dp))
        F3tchSectionHeader(label = "Cloud", modifier = Modifier.padding(horizontal = 10.dp))
        AccountSection()

        Spacer(Modifier.height(18.dp))
        F3tchSectionHeader(label = "Battery", modifier = Modifier.padding(horizontal = 10.dp))
        BatteryProfileRow(
            selected = state.settings.batteryProfile,
            onSelect = viewModel::setBatteryProfile,
        )

        Spacer(Modifier.height(18.dp))
        F3tchSectionHeader(label = "Web fallback", modifier = Modifier.padding(horizontal = 10.dp))
        WebEngineRow(
            selected = state.settings.webSearchEngine,
            onSelect = viewModel::setWebSearchEngine,
        )

        Spacer(Modifier.height(22.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(onClick = viewModel::syncNow, modifier = Modifier.weight(1f)) {
                androidx.compose.material3.Icon(
                    Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.width(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Sync now")
            }
            OutlinedButton(onClick = viewModel::wipeIndex, modifier = Modifier.weight(1f)) {
                Text("Delete index")
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "Nothing f3tch indexes leaves this device. Deleting the index removes " +
                "everything it has stored; sources you leave switched on will rebuild it.",
            style = F3tchTextStyles.ResultMeta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()))
    }
}

/**
 * In-app indexing is a link, not a switch.
 *
 * It is the one source that cannot be honestly enabled from a one-line row:
 * it needs the accessibility permission, an app picker, and enough disclosure
 * for the consent to mean anything. A switch here would be a dark pattern.
 */
@Composable
private fun InAppContentRow(
    active: Boolean,
    allowlistSize: Int,
    onClick: () -> Unit,
) {
    Box(Modifier.padding(horizontal = 14.dp, vertical = 3.dp)) {
        GlassElement(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(F3tchRadius.Row),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Content inside apps", style = F3tchTextStyles.ResultTitle)
                    Text(
                        text = when {
                            active -> "On for $allowlistSize app(s)"
                            else -> "Off · needs accessibility access"
                        },
                        style = F3tchTextStyles.ResultMeta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                androidx.compose.material3.Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OverlayCard(
    overlayEnabled: Boolean,
    glassEnabled: Boolean,
    onOverlayToggle: (Boolean) -> Unit,
    onGlassToggle: (Boolean) -> Unit,
    hideFromCapture: Boolean,
    onHideFromCaptureToggle: (Boolean) -> Unit,
) {
    Column(Modifier.padding(horizontal = 14.dp)) {
        GlassElement(
            modifier = Modifier.fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(F3tchRadius.Row),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        Icons.Rounded.BubbleChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Floating bubble", style = F3tchTextStyles.ResultTitle)
                        Text(
                            "Search from any app. Needs permission to draw over other apps.",
                            style = F3tchTextStyles.ResultMeta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = overlayEnabled, onCheckedChange = onOverlayToggle)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Blur what's behind", style = F3tchTextStyles.ResultTitle)
                        Text(
                            "Uses the system's own window blur. Turns itself off on devices " +
                                "that can't do it, and while battery saver is on.",
                            style = F3tchTextStyles.ResultMeta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = glassEnabled, onCheckedChange = onGlassToggle)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Hide panel from screenshots", style = F3tchTextStyles.ResultTitle)
                        Text(
                            "The panel can show email subjects and in-app text over other " +
                                "apps, so screenshots and screen sharing would capture it.",
                            style = F3tchTextStyles.ResultMeta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = hideFromCapture, onCheckedChange = onHideFromCaptureToggle)
                }
            }
        }
    }
}

@Composable
private fun SourceRow(
    sourceId: SourceId,
    enabled: Boolean,
    status: SourceStatusUi?,
    onToggle: (Boolean) -> Unit,
) {
    Box(Modifier.padding(horizontal = 14.dp, vertical = 3.dp)) {
        GlassElement(
            modifier = Modifier.fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(F3tchRadius.Row),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(sourceId.displayName, style = F3tchTextStyles.ResultTitle)
                    Text(
                        text = status.describe(enabled),
                        style = F3tchTextStyles.ResultMeta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
        }
    }
}

/** Status line: what is indexed, or why nothing is. */
private fun SourceStatusUi?.describe(enabled: Boolean): String = when {
    !enabled -> "Off — nothing indexed"
    this == null -> "Waiting for first sync"
    message != null -> message
    documentCount > 0 -> "$documentCount items indexed"
    else -> "Nothing found yet"
}

@Composable
private fun BatteryProfileRow(
    selected: BatteryProfile,
    onSelect: (BatteryProfile) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BatteryProfile.entries.forEach { profile ->
            com.f3tch.core.designsystem.component.F3tchChip(
                label = profile.displayName,
                selected = profile == selected,
                onClick = { onSelect(profile) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WebEngineRow(
    selected: WebSearchEngine,
    onSelect: (WebSearchEngine) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        WebSearchEngine.entries.forEach { engine ->
            com.f3tch.core.designsystem.component.F3tchChip(
                label = engine.displayName,
                selected = engine == selected,
                onClick = { onSelect(engine) },
            )
        }
    }
}

/** Runtime permissions each source needs, mirrored from the source itself. */
private fun permissionsFor(sourceId: SourceId): List<String> = when (sourceId) {
    SourceId.CONTACTS -> listOf(android.Manifest.permission.READ_CONTACTS)
    SourceId.CALL_LOG -> listOf(android.Manifest.permission.READ_CALL_LOG)
    SourceId.DEVICE_FILES ->
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            listOf(
                android.Manifest.permission.READ_MEDIA_IMAGES,
                android.Manifest.permission.READ_MEDIA_VIDEO,
                android.Manifest.permission.READ_MEDIA_AUDIO,
            )
        } else {
            listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    else -> emptyList()
}
