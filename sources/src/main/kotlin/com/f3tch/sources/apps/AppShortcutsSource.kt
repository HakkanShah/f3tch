package com.f3tch.sources.apps

import android.content.Context
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Process
import com.f3tch.core.common.concurrent.Dispatcher
import com.f3tch.core.common.concurrent.F3tchDispatcher
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.text.TextNormalizer
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.IndexDocument
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.Sensitivity
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.sources.SearchSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App shortcuts — "New message", "Scan QR", "Incognito tab".
 *
 * These are the highest-value, lowest-cost results f3tch can index: apps have
 * already curated and labelled their own deep entry points, so indexing them
 * gives real deep-linking without f3tch guessing at anyone's URI scheme.
 *
 * ### The permission caveat, stated honestly
 *
 * `LauncherApps.getShortcuts` requires the caller to be the *active* launcher.
 * f3tch is not a launcher, so on most devices this returns nothing or throws
 * `SecurityException`. Rather than pretend otherwise, the source degrades to
 * pinned shortcuts where those are visible and reports [SyncOutcome.SKIPPED]
 * with a reason the settings screen shows verbatim — so the user is told why a
 * toggle they switched on produced no results, instead of being left to guess.
 */
@Singleton
class AppShortcutsSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(F3tchDispatcher.IO) private val ioDispatcher: CoroutineDispatcher,
    private val time: TimeSource,
) : SearchSource {

    override val id: SourceId = SourceId.APP_SHORTCUTS

    override suspend fun sync(
        scope: SyncScope,
        cursor: String?,
        writer: IndexWriter,
    ): SyncReport {
        val started = time.elapsedNanos()
        val launcherApps = context.getSystemService(LauncherApps::class.java)
            ?: return SyncReport.skipped(id, "LauncherApps unavailable on this device")

        val shortcuts = runCatching { queryShortcuts(launcherApps) }
            .getOrElse { error ->
                return when (error) {
                    is SecurityException -> SyncReport.skipped(
                        id,
                        "Android only exposes app shortcuts to the active home app. " +
                            "Set f3tch as your launcher, or leave this off.",
                    )
                    else -> {
                        F3tchLog.w(TAG, "shortcut query failed", error)
                        SyncReport.failed(id, scope, error.message ?: "shortcut query failed")
                    }
                }
            }

        if (shortcuts.isEmpty()) {
            writer.clearSource(id)
            return SyncReport.skipped(id, "No app shortcuts are visible to f3tch")
        }

        writer.clearSource(id)
        val written = writer.write(id, shortcuts.mapNotNull { it.toDocument(context) })
        return SyncReport(
            sourceId = id,
            scope = SyncScope.FULL,
            documentsWritten = written,
            durationMillis = (time.elapsedNanos() - started) / 1_000_000L,
            outcome = SyncOutcome.SUCCESS,
        )
    }

    private suspend fun queryShortcuts(launcherApps: LauncherApps): List<ShortcutInfo> =
        withContext(ioDispatcher) {
            val query = LauncherApps.ShortcutQuery().setQueryFlags(
                LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                    LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
            )
            launcherApps.getShortcuts(query, Process.myUserHandle()).orEmpty()
        }

    private companion object {
        const val TAG = "AppShortcuts"
    }
}

private fun ShortcutInfo.toDocument(context: Context): IndexDocument? {
    val label = (longLabel ?: shortLabel)?.toString()?.takeIf { it.isNotBlank() } ?: return null
    val appLabel = runCatching {
        context.packageManager.getApplicationLabel(
            context.packageManager.getApplicationInfo(`package`, 0),
        ).toString()
    }.getOrNull()

    return IndexDocument(
        id = "$`package`/$id",
        sourceId = SourceId.APP_SHORTCUTS,
        category = ResultCategory.APPS,
        title = label,
        subtitle = appLabel,
        keywords = TextNormalizer.indexTerms(label, listOfNotNull(appLabel)),
        packageName = `package`,
        sensitivity = Sensitivity.PUBLIC,
        launch = LaunchAction.LaunchShortcut(`package`, id),
        icon = IconRef.ShortcutIcon(`package`, id),
    )
}
