package com.f3tch.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Syncs Drive and Gmail.
 *
 * Separate from [LocalIndexWorker] because the two have different failure
 * modes and different constraints. Local sources fail for permission reasons
 * and cost nothing but CPU; cloud sources fail for auth and quota reasons and
 * cost mobile data and radio time. Sharing one worker would mean a Gmail quota
 * exhaustion delaying the next contacts sync through WorkManager's per-work
 * backoff.
 *
 * ### Retry policy
 *
 * Only genuinely transient outcomes retry. In particular:
 *
 *  * [SyncOutcome.AUTH_REQUIRED] never retries — the user has to reconnect,
 *    and burning backoff on it would delay the sync that happens after they
 *    do.
 *  * [SyncOutcome.RATE_LIMITED] does not retry either. The orchestrator has
 *    already persisted the server's `Retry-After` as an absolute instant, so
 *    the *next scheduled* pass will respect it. Retrying here would ignore it.
 *  * [SyncOutcome.CURSOR_EXPIRED] returns success: the cursor has been
 *    cleared, and the next pass rebuilds. Retrying immediately would mean a
 *    full re-index triggered by backoff rather than by schedule.
 */
@HiltWorker
class CloudIndexWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val orchestrator: SyncOrchestrator,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val scope = if (inputData.getBoolean(LocalIndexWorker.KEY_FULL, false)) {
            SyncScope.FULL
        } else {
            SyncScope.DELTA
        }
        val only = inputData.getStringArray(LocalIndexWorker.KEY_SOURCES)
            ?.mapNotNull(SourceId::fromKey)
            ?.toSet()

        val reports = orchestrator.sync(targets = only ?: CLOUD_SOURCES, requestedScope = scope)

        reports.forEach { report ->
            F3tchLog.i(
                TAG,
                "${report.sourceId.key}: ${report.outcome} " +
                    "+${report.documentsWritten}/-${report.documentsRemoved}" +
                    (report.message?.let { " ($it)" } ?: ""),
            )
        }

        val shouldRetry = reports.any { it.outcome == SyncOutcome.FAILED } &&
            runAttemptCount < MAX_ATTEMPTS
        return if (shouldRetry) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "CloudIndexWorker"
        private const val MAX_ATTEMPTS = 3

        val CLOUD_SOURCES: Set<SourceId> = setOf(SourceId.GOOGLE_DRIVE, SourceId.GMAIL)
    }
}
