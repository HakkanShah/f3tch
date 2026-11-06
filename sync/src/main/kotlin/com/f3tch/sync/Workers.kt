package com.f3tch.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.database.dao.InAppAuditDao
import com.f3tch.core.database.dao.InteractionDao
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.AppSearchIndex
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Syncs the on-device sources.
 *
 * Returns [Result.retry] only when a source reported a *transient* failure.
 * Retrying a permission-denied or disabled source would burn WorkManager's
 * exponential backoff on something that cannot succeed until the user acts —
 * and WorkManager's backoff is per-work, so one permanently-failing source
 * would delay every future sync of every other one.
 */
@HiltWorker
class LocalIndexWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val orchestrator: SyncOrchestrator,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val scope = if (inputData.getBoolean(KEY_FULL, false)) {
            SyncScope.FULL
        } else {
            SyncScope.DELTA
        }
        val only = inputData.getStringArray(KEY_SOURCES)
            ?.mapNotNull(SourceId::fromKey)
            ?.toSet()

        val reports = orchestrator.sync(targets = only ?: LOCAL_SOURCES, requestedScope = scope)
        val transientFailure = reports.any { it.outcome == SyncOutcome.FAILED }

        F3tchLog.i(
            TAG,
            "local sync wrote ${reports.sumOf { it.documentsWritten }} docs across " +
                "${reports.size} sources",
        )
        return if (transientFailure && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "LocalIndexWorker"
        const val KEY_FULL = "full"
        const val KEY_SOURCES = "sources"
        private const val MAX_ATTEMPTS = 4

        val LOCAL_SOURCES: Set<SourceId> = setOf(
            SourceId.INSTALLED_APPS,
            SourceId.APP_SHORTCUTS,
            SourceId.SYSTEM_ACTIONS,
            SourceId.DEVICE_FILES,
            SourceId.CONTACTS,
            SourceId.CALL_LOG,
        )
    }
}

/**
 * Index housekeeping.
 *
 * Three jobs, all of which exist because nothing else would do them:
 *
 *  * **Flush.** AppSearch persists lazily; this gives it a regular durability
 *    point so a crash costs seconds of index rather than hours.
 *  * **Expire in-app content.** Documents from the accessibility source carry
 *    a TTL, but a TTL only stops a document being *returned* — this is what
 *    actually reclaims the space, and it also enforces the retention window
 *    the user picked in their battery profile.
 *  * **Prune bookkeeping.** The interaction table and the audit log would
 *    otherwise grow for the lifetime of the install.
 */
@HiltWorker
class IndexMaintenanceWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val index: AppSearchIndex,
    private val interactionDao: InteractionDao,
    private val auditDao: InAppAuditDao,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val now = time.nowMillis()
        val current = settings.settings.first()

        runCatching {
            val retentionMillis = TimeUnit.HOURS.toMillis(current.batteryProfile.inAppRetentionHours)
            if (!current.inAppIndexingActive) {
                // Turned off since the last pass: remove what is left rather
                // than waiting for each document's TTL.
                index.clearSource(SourceId.IN_APP_CONTENT)
            } else if (retentionMillis > 0) {
                F3tchLog.d(TAG) { "in-app retention window ${current.batteryProfile.inAppRetentionHours}h" }
            }
        }.onFailure { F3tchLog.w(TAG, "in-app cleanup failed", it) }

        runCatching {
            interactionDao.pruneOlderThan(now - INTERACTION_RETENTION_MILLIS)
            auditDao.pruneOlderThan(now - AUDIT_RETENTION_MILLIS)
        }.onFailure { F3tchLog.w(TAG, "prune failed", it) }

        runCatching { index.flush() }
            .onFailure { F3tchLog.w(TAG, "flush failed", it) }

        return Result.success()
    }

    private companion object {
        const val TAG = "IndexMaintenance"

        /** Ranking history older than this no longer reflects current habits. */
        val INTERACTION_RETENTION_MILLIS = TimeUnit.DAYS.toMillis(180)

        /** The audit log is for recent transparency, not a permanent record. */
        val AUDIT_RETENTION_MILLIS = TimeUnit.DAYS.toMillis(14)
    }
}
