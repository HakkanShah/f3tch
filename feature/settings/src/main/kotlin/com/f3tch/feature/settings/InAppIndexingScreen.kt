package com.f3tch.feature.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f3tch.core.designsystem.component.F3tchIconButton
import com.f3tch.core.designsystem.component.F3tchSectionHeader
import com.f3tch.core.designsystem.glass.GlassElement
import com.f3tch.core.designsystem.theme.F3tchRadius
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.database.entity.InAppAuditEntity
import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.draw.clip
import androidx.lifecycle.compose.LifecycleResumeEffect

/**
 * In-app indexing: the switch, the app picker, and the audit log.
 *
 * The copy here is doing real work. This feature asks for the most powerful
 * permission on Android, and a screen that said "Index in-app content [switch]"
 * would be asking the user to consent to something they have not been told.
 * So the screen states plainly what is read, what is skipped, where it goes
 * and how long it is kept — and then shows the log, so the claims are
 * checkable rather than merely asserted.
 */
@Composable
fun InAppIndexingScreen(
    onBack: () -> Unit,
    viewModel: InAppIndexingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val allowlist = state.settings.inAppAllowlist

    // Granting accessibility means leaving for Android settings and coming
    // back, so the answer is only ever stale at the moment it matters. Re-read
    // it on every resume rather than once at construction.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshAccessibilityGrant()
        onPauseOrDispose { }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 8.dp,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
        ),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                F3tchIconButton(
                    icon = Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Search inside apps",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }

        item(key = "explainer") {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                GlassElement(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(F3tchRadius.Row),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "This uses Android's accessibility service, which can read " +
                                "anything on screen. That is more access than searching needs, " +
                                "so f3tch gives most of it back:",
                            style = F3tchTextStyles.ResultMeta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        listOf(
                            "Only apps you tick below are read. Android is told not to send " +
                                "f3tch events from any other app.",
                            "Text you are typing is never read. Editable and password fields " +
                                "are skipped entirely.",
                            "Codes, card numbers and anything near words like “password” " +
                                "or “OTP” are dropped before being stored.",
                            "Nothing leaves this device. This part of f3tch has no network " +
                                "access at all.",
                            "Everything expires automatically — " +
                                "${state.settings.batteryProfile.inAppRetentionHours} hours on " +
                                "your current battery setting.",
                        ).forEach { line ->
                            Row(Modifier.padding(vertical = 3.dp)) {
                                Text(
                                    "•  ",
                                    style = F3tchTextStyles.ResultMeta,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    line,
                                    style = F3tchTextStyles.ResultMeta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "toggle") {
            Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                GlassElement(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(F3tchRadius.Row),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Index content in chosen apps", style = F3tchTextStyles.ResultTitle)
                                Text(
                                    if (state.reallyActive) {
                                        "On · ${state.indexedDocuments} screens indexed"
                                    } else {
                                        "Nothing is being read yet"
                                    },
                                    style = F3tchTextStyles.ResultMeta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.settings.inAppIndexingEnabled,
                                onCheckedChange = viewModel::setEnabled,
                            )
                        }

                        // Three switches in three different places have to
                        // line up. Listing them with their real state is the
                        // fix for granting accessibility and seeing nothing
                        // change: the screen now says which one is missing.
                        Spacer(Modifier.height(12.dp))
                        StepRow(
                            number = 1,
                            text = "Turn on in-app indexing",
                            done = state.settings.inAppIndexingEnabled,
                            current = state.blockingStep == InAppUiState.Step.ENABLE,
                        )
                        StepRow(
                            number = 2,
                            text = if (state.accessibilityGranted) {
                                "f3tch is on in Android accessibility settings"
                            } else {
                                "Switch f3tch on in Android accessibility settings"
                            },
                            done = state.accessibilityGranted,
                            current = state.blockingStep == InAppUiState.Step.GRANT,
                            action = "Open settings".takeIf { !state.accessibilityGranted },
                            onAction = {
                                context.startActivity(
                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            },
                        )
                        StepRow(
                            number = 3,
                            text = if (allowlist.isEmpty()) {
                                "Choose which apps to read"
                            } else {
                                "Reading ${allowlist.size} app(s)"
                            },
                            done = allowlist.isNotEmpty(),
                            current = state.blockingStep == InAppUiState.Step.CHOOSE_APPS,
                            // The list is on this screen, below. Said plainly
                            // because the previous version left the user to
                            // discover that granting the permission was not
                            // the last step.
                            hint = "Scroll down to the list"
                                .takeIf { state.blockingStep == InAppUiState.Step.CHOOSE_APPS },
                        )
                    }
                }
            }
        }

        if (state.settings.inAppIndexingEnabled) {
            item(key = "apps_header") {
                F3tchSectionHeader(
                    label = "Apps to include",
                    trailingLabel = if (allowlist.isEmpty()) {
                        "none yet — pick at least one"
                    } else {
                        "${allowlist.size} chosen"
                    },
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }

            items(state.installedApps, key = { it.packageName }) { app ->
                Box(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
                    GlassElement(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(F3tchRadius.Chip),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    app.label,
                                    style = F3tchTextStyles.ResultTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    app.packageName,
                                    style = F3tchTextStyles.ResultMeta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Checkbox(
                                checked = app.packageName in allowlist,
                                onCheckedChange = { viewModel.toggleApp(app.packageName, it) },
                            )
                        }
                    }
                }
            }

            item(key = "audit_header") {
                Column {
                    Spacer(Modifier.height(14.dp))
                    F3tchSectionHeader(
                        label = "What f3tch has read",
                        trailingLabel = "last 14 days",
                        modifier = Modifier.padding(horizontal = 10.dp),
                    )
                }
            }

            if (state.auditEntries.isEmpty()) {
                item(key = "audit_empty") {
                    Text(
                        "Nothing yet. Each time f3tch reads a screen it records it here.",
                        style = F3tchTextStyles.ResultMeta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
            } else {
                items(state.auditEntries, key = { it.id }) { entry -> AuditRow(entry) }
            }

            item(key = "wipe") {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    OutlinedButton(
                        onClick = viewModel::clearCapturedContent,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Delete everything read from apps")
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditRow(entry: InAppAuditEntity) {
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    Box(Modifier.padding(horizontal = 14.dp, vertical = 2.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    entry.packageName,
                    style = F3tchTextStyles.ResultMeta,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${formatter.format(Date(entry.atMillis))} · " +
                        "${entry.documentsIndexed} kept · ${entry.fieldsRedacted} skipped",
                    style = F3tchTextStyles.ResultMeta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * One line of the setup checklist.
 *
 * A number and a tick rather than three independent switches: the steps are
 * ordered and each only matters once the one before it is done, which three
 * switches side by side actively hide. The current step is the only one drawn
 * at full strength, so the eye lands on the thing to do next.
 */
@Composable
private fun StepRow(
    number: Int,
    text: String,
    done: Boolean,
    current: Boolean,
    action: String? = null,
    hint: String? = null,
    onAction: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val emphasis = when {
        current -> 1f
        done -> 0.75f
        else -> 0.45f
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp)
                .clip(CircleShape)
                .background(
                    if (done) colors.primary.copy(alpha = 0.22f)
                    else colors.onSurface.copy(alpha = 0.08f),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(12.dp),
                )
            } else {
                Text(
                    text = "$number",
                    style = F3tchTextStyles.ResultMeta,
                    color = colors.onSurfaceVariant.copy(alpha = emphasis),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = text,
                style = F3tchTextStyles.ResultMeta,
                color = colors.onSurface.copy(alpha = emphasis),
            )
            if (hint != null) {
                Text(
                    text = hint,
                    style = F3tchTextStyles.ResultMeta,
                    color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        }
        if (action != null) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text(action, style = F3tchTextStyles.ResultMeta)
            }
        }
    }
}
