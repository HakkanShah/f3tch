package com.f3tch.sources.apps

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.f3tch.core.common.log.F3tchLog
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Keeps the app index honest when packages come and go.
 *
 * ### Why a manifest receiver rather than a periodic resync
 *
 * `PACKAGE_ADDED` / `REMOVED` are among the few broadcasts still delivered to
 * manifest-declared receivers on modern Android, and they are exactly the
 * signal needed: an app the user just installed must be findable immediately,
 * and an uninstalled one must stop appearing at once (tapping it would throw).
 * Polling for this would mean either a stale index or a wake-up every few
 * minutes to detect something the system already knows.
 *
 * The receiver itself does almost nothing — it hands off to
 * [AppIndexRefreshScheduler] and returns. A `BroadcastReceiver` runs on the
 * main thread with a ~10s budget and no guarantee the process survives
 * afterwards, so enumerating 400 packages here would be both janky and
 * unreliable.
 */
@AndroidEntryPoint
class PackageChangeReceiver : BroadcastReceiver() {

    @Inject lateinit var scheduler: AppIndexRefreshScheduler

    override fun onReceive(context: Context, intent: Intent) {
        val packageName = intent.data?.schemeSpecificPart
        // A "replaced" broadcast arrives as REMOVED+ADDED with this extra set
        // on the REMOVED half; acting on it would needlessly clear and rebuild.
        val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        if (intent.action == Intent.ACTION_PACKAGE_REMOVED && isReplacing) return

        F3tchLog.i(TAG, "package change ${intent.action} for $packageName")
        scheduler.requestAppIndexRefresh(packageName)
    }

    private companion object {
        const val TAG = "PackageChange"
    }
}

/**
 * Indirection so [PackageChangeReceiver] does not depend on WorkManager (and
 * therefore on `:sync`, which depends on `:sources`).
 *
 * Bound in `:app`, which can reach both the work scheduler and the icon cache.
 */
interface AppIndexRefreshScheduler {
    /**
     * @param changedPackage the package that changed, when known, so the
     *   implementation can also drop that package's cached icon.
     */
    fun requestAppIndexRefresh(changedPackage: String?)
}
