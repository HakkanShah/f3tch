package com.f3tch.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.datastore.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Re-arms scheduled work after a reboot or an app update.
 *
 * WorkManager survives reboots on its own, but content-URI triggers do not —
 * they are JobScheduler jobs whose trigger state is lost. Without this, delta
 * syncing would silently stop working after the first reboot and only the
 * periodic fallback would remain.
 *
 * `MY_PACKAGE_REPLACED` is handled for the same reason: an update cancels
 * pending jobs.
 */
@AndroidEntryPoint
class BootCompletedReceiver : BroadcastReceiver() {

    @Inject lateinit var scheduler: SyncScheduler
    @Inject lateinit var settings: SettingsRepository

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        F3tchLog.i(TAG, "re-arming scheduled work after $action")

        // goAsync() would hold the receiver open; the work here is a handful of
        // enqueues and a single preference read, so a detached scope on IO is
        // both sufficient and cheaper than keeping the broadcast alive.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val current = settings.settings.first()
                scheduler.schedule(current.batteryProfile)
            } catch (e: Exception) {
                F3tchLog.w(TAG, "failed to re-arm work", e)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
