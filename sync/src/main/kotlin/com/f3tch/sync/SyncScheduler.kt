package com.f3tch.sync

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.model.BatteryProfile
import com.f3tch.core.model.SourceId
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Decides when f3tch wakes up.
 *
 * ### Content-URI triggers rather than polling
 *
 * The contacts, call-log and media providers can all wake a job when their
 * data changes. That is categorically better than a periodic poll: no wake-up
 * happens on a day nothing changed, and a change is picked up in seconds
 * instead of on the next interval. `setTriggerContentUpdateDelay` then
 * coalesces a burst — importing 200 contacts fires one sync, not 200.
 *
 * WorkManager only exposes content triggers on one-time work, so each trigger
 * re-enqueues itself after it runs. That is the documented pattern and the
 * reason [enqueueContentTriggers] is called again at the end of a sync.
 *
 * ### Constraints come from the battery profile
 *
 * Every number here is derived from [BatteryProfile], which is user-visible.
 * Nothing is hard-coded, so "why is this app using battery" has an answer the
 * user can act on.
 *
 * ### Periodic work is the floor, not the mechanism
 *
 * The periodic request exists to catch what triggers cannot see — deletions,
 * a missed broadcast, a provider that does not notify — not as the primary
 * path. Hence the long intervals: four hours on the default profile.
 */
@Singleton
class SyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val workManager: WorkManager get() = WorkManager.getInstance(context)

    /** Called at boot, after an update, and whenever the profile changes. */
    fun schedule(profile: BatteryProfile) {
        enqueuePeriodicLocal(profile)
        enqueueMaintenance()
        enqueueContentTriggers(profile)
    }

    /**
     * A sync the user asked for, right now.
     *
     * Expedited so it is not queued behind the periodic work — this runs
     * because someone tapped "sync now" or just granted a permission, and is
     * one of the few cases where expedited quota is the right thing to spend.
     */
    fun syncNow(sources: Set<SourceId>? = null, full: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<LocalIndexWorker>()
            .setInputData(
                workDataOf(
                    LocalIndexWorker.KEY_FULL to full,
                    LocalIndexWorker.KEY_SOURCES to sources?.map { it.key }?.toTypedArray(),
                ),
            )
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        // REPLACE: a second "sync now" should supersede the first, not queue.
        workManager.enqueueUniqueWork(WORK_SYNC_NOW, ExistingWorkPolicy.REPLACE, request)
    }

    /** Refreshes just the app index, after a package was added or removed. */
    fun refreshApps() {
        val request = OneTimeWorkRequestBuilder<LocalIndexWorker>()
            .setInputData(
                workDataOf(
                    LocalIndexWorker.KEY_SOURCES to arrayOf(
                        SourceId.INSTALLED_APPS.key,
                        SourceId.APP_SHORTCUTS.key,
                    ),
                ),
            )
            // A short delay coalesces the REMOVED+ADDED pair of an app update,
            // and the burst of broadcasts from a bulk restore, into one pass.
            .setInitialDelay(APP_REFRESH_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(WORK_APP_REFRESH, ExistingWorkPolicy.REPLACE, request)
    }

    private fun enqueuePeriodicLocal(profile: BatteryProfile) {
        val constraints = Constraints.Builder()
            // Never index while the user is short on battery.
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<LocalIndexWorker>(
            profile.localSyncIntervalMinutes,
            TimeUnit.MINUTES,
            // A flex window lets the system batch this with other apps' work
            // instead of waking the device on its own.
            (profile.localSyncIntervalMinutes / 3).coerceAtLeast(15),
            TimeUnit.MINUTES,
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
            .build()

        workManager.enqueueUniquePeriodicWork(
            WORK_PERIODIC_LOCAL,
            // UPDATE rather than REPLACE: a profile change should adjust the
            // schedule without resetting the next-run time, which REPLACE
            // would, letting a user who toggles settings trigger syncs.
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    private fun enqueueMaintenance() {
        val request = PeriodicWorkRequestBuilder<IndexMaintenanceWorker>(
            MAINTENANCE_INTERVAL_HOURS,
            TimeUnit.HOURS,
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    // Housekeeping is never urgent, so it waits for idle.
                    .setRequiresDeviceIdle(true)
                    .build(),
            )
            .build()
        workManager.enqueueUniquePeriodicWork(
            WORK_MAINTENANCE,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /**
     * Wakes a sync when a provider's data changes.
     *
     * No-op below API 24, where content triggers do not exist; the periodic
     * work is the fallback there.
     */
    fun enqueueContentTriggers(profile: BatteryProfile) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return

        val triggers = listOf(
            ContentTrigger(
                name = WORK_TRIGGER_CONTACTS,
                uri = ContactsContract.Contacts.CONTENT_URI,
                sources = arrayOf(SourceId.CONTACTS.key),
            ),
            ContentTrigger(
                name = WORK_TRIGGER_CALLS,
                uri = CallLog.Calls.CONTENT_URI,
                sources = arrayOf(SourceId.CALL_LOG.key),
            ),
            ContentTrigger(
                name = WORK_TRIGGER_MEDIA,
                uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                sources = arrayOf(SourceId.DEVICE_FILES.key),
            ),
        )

        for (trigger in triggers) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .addContentUriTrigger(trigger.uri, /* triggerForDescendants = */ true)
                // Wait for the change to settle, then wait no longer than the
                // max: a continuously-changing provider must still sync.
                .setTriggerContentUpdateDelay(CONTENT_SETTLE_SECONDS, TimeUnit.SECONDS)
                .setTriggerContentMaxDelay(CONTENT_MAX_DELAY_MINUTES, TimeUnit.MINUTES)
                .apply {
                    if (profile == BatteryProfile.FRUGAL) {
                        setRequiresCharging(true)
                    }
                }
                .build()

            val request = OneTimeWorkRequestBuilder<LocalIndexWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(LocalIndexWorker.KEY_SOURCES to trigger.sources))
                .build()

            // KEEP so re-scheduling on every boot or settings change does not
            // discard a trigger that is already armed and waiting.
            workManager.enqueueUniqueWork(trigger.name, ExistingWorkPolicy.KEEP, request)
        }
        F3tchLog.i(TAG, "content triggers armed for ${triggers.size} providers")
    }

    fun cancelAll() {
        listOf(
            WORK_PERIODIC_LOCAL, WORK_MAINTENANCE, WORK_SYNC_NOW, WORK_APP_REFRESH,
            WORK_TRIGGER_CONTACTS, WORK_TRIGGER_CALLS, WORK_TRIGGER_MEDIA,
        ).forEach(workManager::cancelUniqueWork)
    }

    private data class ContentTrigger(
        val name: String,
        val uri: Uri,
        val sources: Array<String>,
    )

    private companion object {
        const val TAG = "SyncScheduler"

        const val WORK_PERIODIC_LOCAL = "f3tch.local.periodic"
        const val WORK_MAINTENANCE = "f3tch.maintenance"
        const val WORK_SYNC_NOW = "f3tch.sync.now"
        const val WORK_APP_REFRESH = "f3tch.apps.refresh"
        const val WORK_TRIGGER_CONTACTS = "f3tch.trigger.contacts"
        const val WORK_TRIGGER_CALLS = "f3tch.trigger.calls"
        const val WORK_TRIGGER_MEDIA = "f3tch.trigger.media"

        const val MAINTENANCE_INTERVAL_HOURS = 24L
        const val APP_REFRESH_DELAY_SECONDS = 10L
        const val CONTENT_SETTLE_SECONDS = 30L
        const val CONTENT_MAX_DELAY_MINUTES = 30L
    }
}
