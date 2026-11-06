package com.f3tch.sync

import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.common.time.TimeSource
import com.f3tch.core.database.dao.SourceStateDao
import com.f3tch.core.database.entity.SourceStateEntity
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.IndexWriter
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.SyncReport
import com.f3tch.core.model.SyncScope
import com.f3tch.sources.SourceRegistry
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs sources and persists what happened.
 *
 * All the policy that is not "when to wake up" lives here, so the workers stay
 * thin and the decisions are testable without WorkManager:
 *
 *  * **Permission and setting gates.** A source that is switched off, or whose
 *    permission was revoked, is skipped before it can do any work — and its
 *    indexed documents are dropped, so switching a source off actually removes
 *    its data rather than merely hiding it.
 *  * **Cursor handling.** A source that reports [SyncOutcome.CURSOR_EXPIRED]
 *    has its cursor cleared, so the next pass is a full rebuild. This is the
 *    case every delta-sync implementation gets wrong by retrying forever with
 *    a token the server has already rejected.
 *  * **Server-advised backoff.** [SyncReport.retryAfterMillis] is persisted as
 *    an absolute instant and honoured on the next pass. A 429 means *do not
 *    call again yet*, and treating it as a generic failure to retry is how an
 *    app gets its API quota revoked.
 *  * **One flush per pass.** AppSearch is told to persist once at the end
 *    rather than after each source, because a flush is an fsync and doing it
 *    per source turns one sync into several.
 */
@Singleton
class SyncOrchestrator @Inject constructor(
    private val registry: SourceRegistry,
    /**
     * The interface, not `AppSearchIndex`. The orchestrator holds the most
     * consequential policy in the app — when a cursor is invalidated, when a
     * disabled source's data is deleted, when a server-advised backoff is
     * honoured — and all of it has to be testable without an Android device.
     */
    private val index: IndexWriter,
    private val sourceStateDao: SourceStateDao,
    private val settings: SettingsRepository,
    private val permissions: SyncPermissionChecker,
    private val time: TimeSource,
) {

    /**
     * Syncs [targets], or every enabled indexable source when null.
     *
     * @return one report per source attempted.
     */
    suspend fun sync(
        targets: Set<SourceId>? = null,
        requestedScope: SyncScope = SyncScope.DELTA,
    ): List<SyncReport> {
        val current = settings.settings.first()
        val reports = ArrayList<SyncReport>()
        var wroteAnything = false

        for (source in registry.indexable) {
            val id = source.id
            if (targets != null && id !in targets) continue

            if (!current.isEnabled(id)) {
                // Disabled means gone, not hidden.
                runCatching { index.clearSource(id) }
                sourceStateDao.delete(id.key)
                continue
            }

            val missing = source.requiredPermissions.filterNot(permissions::isGranted)
            if (missing.isNotEmpty()) {
                val report = SyncReport.skipped(id, "Waiting for permission: ${missing.joinToString()}")
                persist(report, previous = sourceStateDao.get(id.key))
                reports += report
                continue
            }

            val previous = sourceStateDao.get(id.key)
            val now = time.nowMillis()
            if (previous != null && previous.retryNotBeforeMillis > now) {
                reports += SyncReport.skipped(
                    id,
                    "Backing off until ${previous.retryNotBeforeMillis}",
                )
                continue
            }

            // A source with no stored cursor cannot do a delta, whatever was
            // requested.
            val scope = if (previous?.cursor == null) SyncScope.FULL else requestedScope

            val report = runCatching { source.sync(scope, previous?.cursor, index) }
                .getOrElse { error ->
                    F3tchLog.w(TAG, "sync failed for ${id.key}", error)
                    SyncReport.failed(id, scope, error.message ?: error::class.java.simpleName)
                }

            if (report.documentsWritten > 0 || report.documentsRemoved > 0) wroteAnything = true
            persist(report, previous)
            reports += report
        }

        if (wroteAnything) index.flush()
        return reports
    }

    private suspend fun persist(report: SyncReport, previous: SourceStateEntity?) {
        val now = time.nowMillis()
        val failed = report.outcome == SyncOutcome.FAILED ||
            report.outcome == SyncOutcome.RATE_LIMITED
        val consecutive = if (failed) (previous?.consecutiveFailures ?: 0) + 1 else 0

        val cursor = when (report.outcome) {
            // Clearing the cursor is what forces the next pass to rebuild.
            SyncOutcome.CURSOR_EXPIRED -> null
            SyncOutcome.SUCCESS -> report.cursor ?: previous?.cursor
            // A failed pass must not advance the cursor, or the changes it
            // failed to read would be skipped forever.
            else -> previous?.cursor
        }

        val documentCount = when (report.outcome) {
            SyncOutcome.SUCCESS -> runCatching { index.countFor(report.sourceId) }
                .getOrDefault(previous?.documentCount ?: 0)
            else -> previous?.documentCount ?: 0
        }

        sourceStateDao.upsert(
            SourceStateEntity(
                sourceKey = report.sourceId.key,
                cursor = cursor,
                lastSyncAtMillis = now,
                lastSuccessAtMillis = if (report.outcome == SyncOutcome.SUCCESS) {
                    now
                } else {
                    previous?.lastSuccessAtMillis ?: 0L
                },
                documentCount = documentCount,
                lastOutcome = report.outcome.name,
                lastMessage = report.message,
                consecutiveFailures = consecutive,
                retryNotBeforeMillis = report.retryAfterMillis?.let { now + it } ?: 0L,
            ),
        )
    }

    /** Drops every indexed document and all sync bookkeeping. */
    suspend fun wipeEverything() {
        runCatching { index.clearAll() }
            .onFailure { F3tchLog.w(TAG, "index wipe failed", it) }
        sourceStateDao.clear()
    }

    private companion object {
        const val TAG = "SyncOrchestrator"
    }
}

/** Indirection over `ContextCompat.checkSelfPermission`, so policy is testable. */
interface SyncPermissionChecker {
    fun isGranted(permission: String): Boolean
}
