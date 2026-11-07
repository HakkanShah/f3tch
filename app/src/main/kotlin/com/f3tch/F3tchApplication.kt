package com.f3tch

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.f3tch.core.common.concurrent.ApplicationScope
import com.f3tch.core.common.crash.CrashReporter
import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.sync.SyncScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Application entry point.
 *
 * ### Why WorkManager is initialised here rather than by its own provider
 *
 * The manifest removes `WorkManagerInitializer`. If WorkManager initialised
 * itself from a `ContentProvider` it would do so *before* Hilt's component is
 * ready, and the [HiltWorkerFactory] would not be installed — so the first
 * worker to run would fail to construct. Implementing
 * [Configuration.Provider] defers initialisation to first use, by which time
 * injection is available.
 *
 * ### Startup cost
 *
 * Nothing blocking happens in [onCreate]. Scheduling work reads a preference,
 * which is a disk hit, so it is pushed onto the application scope rather than
 * run inline — `Application.onCreate` is on the critical path to first frame
 * and a DataStore read there is a measurable cold-start regression.
 */
@HiltAndroidApp
class F3tchApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var syncScheduler: SyncScheduler
    @Inject lateinit var settings: SettingsRepository

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) android.util.Log.DEBUG else android.util.Log.WARN)
            .build()

    override fun onCreate() {
        super.onCreate()
        F3tchLog.debugEnabled = BuildConfig.DEBUG
        // Installed first, so a crash during the rest of startup is still
        // captured. Costs one handler registration and no I/O.
        CrashReporter.install(this)

        applicationScope.launch {
            runCatching {
                val current = settings.settings.first()
                syncScheduler.schedule(current.batteryProfile)
            }.onFailure { F3tchLog.w(TAG, "could not schedule sync", it) }
        }
    }

    private companion object {
        const val TAG = "F3tchApplication"
    }
}
