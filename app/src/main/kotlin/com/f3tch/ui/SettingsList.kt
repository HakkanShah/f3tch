package com.f3tch.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.component.F3tchChip
import com.f3tch.core.designsystem.icon.F3tchIcons
import com.f3tch.core.designsystem.theme.F3tchTints
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.model.BatteryProfile
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.WebSearchEngine
import com.f3tch.feature.settings.AccountSection

/**
 * The settings body, shown when the search box is empty.
 *
 * A `LazyColumn` rather than a scrolling `Column`: it takes `contentPadding`,
 * which is what lets content scroll *under* the navigation bar while still
 * being fully reachable — the behaviour the previous `Column.padding()` got
 * backwards.
 */
@Composable
internal fun SettingsList(
    state: HomeUiState,
    bottomInset: Dp,
    onOpenInAppIndexing: () -> Unit,
    onSourceToggle: (SourceId, Boolean) -> Unit,
    onOverlayToggle: (Boolean) -> Unit,
    viewModel: HomeViewModel,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomInset + 28.dp),
    ) {
        item(key = "overlay_label") { SettingsSectionLabel("Overlay") }

        item(key = "overlay") {
            SettingsGroup {
                SettingRow(
                    title = "Floating bubble",
                    subtitle = "Search from any app",
                    icon = F3tchIcons.Bubble,
                    iconTint = F3tchTints.Amber,
                    checked = state.settings.overlayEnabled,
                    onCheckedChange = onOverlayToggle,
                )
                RowDivider()
                SettingRow(
                    title = "Blur what's behind",
                    subtitle = "Off automatically when the device can't, or in battery saver",
                    icon = F3tchIcons.Blur,
                    iconTint = F3tchTints.Teal,
                    checked = state.settings.glassEnabled,
                    onCheckedChange = viewModel::setGlassEnabled,
                )
                RowDivider()
                SettingRow(
                    title = "Hide from screenshots",
                    subtitle = "Keeps the panel out of screen recordings and sharing",
                    icon = F3tchIcons.HiddenFromCapture,
                    iconTint = F3tchTints.Sage,
                    checked = state.settings.hidePanelFromCapture,
                    onCheckedChange = viewModel::setHidePanelFromCapture,
                )
            }
        }

        item(key = "sources_label") { SettingsSectionLabel("What f3tch indexes") }

        item(key = "sources") {
            SettingsGroup {
                val indexable = SourceId.indexed.filter {
                    it != SourceId.GOOGLE_DRIVE && it != SourceId.GMAIL
                }
                indexable.forEachIndexed { index, sourceId ->
                    if (index > 0) RowDivider()
                    if (sourceId == SourceId.IN_APP_CONTENT) {
                        // The one source that cannot honestly be a switch: it
                        // needs the accessibility permission, an app picker
                        // and real disclosure before consent means anything.
                        SettingRow(
                            title = "Content inside apps",
                            subtitle = if (state.settings.inAppIndexingActive) {
                                "On for ${state.settings.inAppAllowlist.size} app(s)"
                            } else {
                                "Off · needs accessibility access"
                            },
                            onClick = onOpenInAppIndexing,
                            showChevron = true,
                        )
                    } else {
                        SettingRow(
                            title = sourceId.displayName,
                            subtitle = state.sourceStatus[sourceId.key]
                                .describe(state.settings.isEnabled(sourceId)),
                            icon = F3tchIcons.forSource(sourceId),
                            iconTint = F3tchIcons.tintFor(sourceId),
                            checked = state.settings.isEnabled(sourceId),
                            onCheckedChange = { onSourceToggle(sourceId, it) },
                        )
                    }
                }
            }
        }

        item(key = "cloud_label") { SettingsSectionLabel("Cloud") }
        item(key = "cloud") { AccountSection() }

        item(key = "battery_label") { SettingsSectionLabel("Battery") }
        item(key = "battery") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BatteryProfile.entries.forEach { profile ->
                    F3tchChip(
                        label = profile.displayName,
                        selected = profile == state.settings.batteryProfile,
                        onClick = { viewModel.setBatteryProfile(profile) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        item(key = "web_label") { SettingsSectionLabel("Web fallback") }
        item(key = "web") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WebSearchEngine.entries.forEach { engine ->
                    F3tchChip(
                        label = engine.displayName,
                        selected = engine == state.settings.webSearchEngine,
                        onClick = { viewModel.setWebSearchEngine(engine) },
                    )
                }
            }
        }

        if (state.lastCrash != null) {
            item(key = "crash_label") { SettingsSectionLabel("Diagnostics") }
            item(key = "crash") {
                CrashReportCard(
                    report = state.lastCrash,
                    onCopy = viewModel::copyCrashReport,
                    onDismiss = viewModel::clearCrashReport,
                )
            }
        }

        item(key = "actions") {
            Spacer(Modifier.height(26.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(onClick = viewModel::syncNow, modifier = Modifier.weight(1f)) {
                    Text("Sync now")
                }
                OutlinedButton(onClick = viewModel::wipeIndex, modifier = Modifier.weight(1f)) {
                    Text("Delete index")
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Nothing f3tch indexes leaves this device. Deleting the index removes " +
                    "everything it has stored; sources you leave switched on will rebuild it.",
                style = F3tchTextStyles.ResultMeta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 22.dp),
            )
        }
    }
}

/**
 * Status line for a source.
 *
 * Raw provider errors must never reach this string. The first build printed
 * `Invalid token LIMIT` — a SQL parser message — directly under "Call
 * history", which tells the user nothing and looks broken. Anything that is
 * not a message f3tch wrote itself is replaced with plain language, and the
 * detail stays in the log.
 */
internal fun SourceStatusUi?.describe(enabled: Boolean): String = when {
    !enabled -> "Off"
    this == null -> "Waiting for first sync"
    outcome == SyncOutcome.AUTH_REQUIRED -> "Needs you to reconnect"
    outcome == SyncOutcome.RATE_LIMITED -> "Paused · too many requests, retrying later"
    outcome == SyncOutcome.FAILED -> "Couldn't finish — will retry"
    message != null && message.looksLikeInternalError() -> "Couldn't finish — will retry"
    message != null -> message
    documentCount > 0 -> "$documentCount items indexed"
    else -> "Nothing found yet"
}

/**
 * Heuristic for "this came from a provider, not from us".
 *
 * Deliberately broad. Showing a slightly generic message is a small cost;
 * showing a stack-trace fragment is what made the app look broken.
 */
private fun String.looksLikeInternalError(): Boolean {
    val lowered = lowercase()
    return lowered.contains("exception") ||
        lowered.contains("token") ||
        lowered.contains("sqlite") ||
        lowered.contains("cursor") ||
        lowered.contains("null") ||
        contains("java.") ||
        contains("android.database")
}
