package com.f3tch.feature.overlay

import com.f3tch.core.common.log.F3tchLog
import com.f3tch.core.index.AppSearchIndex
import com.f3tch.sources.apps.InstalledAppsSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pays the one-off costs before the user can notice them.
 *
 * Two things are slow exactly once: opening the AppSearch session (which has
 * to read and validate the schema off disk) and enumerating installed apps
 * (hundreds of package-manager calls). Both would otherwise land on the first
 * keystroke after the overlay opens — the single worst moment for them.
 *
 * Failures are logged and swallowed: warm-up is an optimisation, and a device
 * where it fails should still have a working search box, just a slower first
 * query.
 */
@Singleton
class OverlayWarmUp @Inject constructor(
    private val index: AppSearchIndex,
    private val installedApps: InstalledAppsSource,
) {
    suspend fun run() {
        runCatching { index.warmUp() }
            .onFailure { F3tchLog.w(TAG, "index warm-up failed", it) }
        runCatching { installedApps.ensureLoaded() }
            .onFailure { F3tchLog.w(TAG, "app list warm-up failed", it) }
    }

    private companion object {
        const val TAG = "OverlayWarmUp"
    }
}
