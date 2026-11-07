package com.f3tch.feature.overlay

import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi

/**
 * Quick Settings tile that toggles the overlay.
 *
 * The most useful entry point f3tch has: it is reachable from the lock screen
 * and from inside any full-screen app, with no gesture to learn.
 *
 * ### `startActivityAndCollapse` is deprecated for a reason
 *
 * On API 34+ a tile may not start an activity with the old method. The current
 * contract is to pass a `PendingIntent`, so that is what this does, with the
 * legacy path kept for older versions rather than dropped — a tile that
 * silently does nothing is worse than a deprecation warning.
 */
@RequiresApi(Build.VERSION_CODES.N)
class F3tchTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    /**
     * Routes everything through [OverlayTrampolineActivity].
     *
     * The tile must **not** call `startForegroundService` itself. A Quick
     * Settings tile runs with the app in the background, and since Android 12
     * a background foreground-service start throws
     * `ForegroundServiceStartNotAllowedException` — which crashes the app the
     * moment someone taps the tile. Starting an activity is allowed from a
     * tile, and the trampoline (which is foreground by the time it runs) can
     * legally start the service.
     */
    override fun onClick() {
        super.onClick()
        val intent = if (Settings.canDrawOverlays(this)) {
            Intent(this, OverlayTrampolineActivity::class.java)
        } else {
            Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.fromParts("package", packageName, null),
            )
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        startTileActivity(intent)
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val granted = Settings.canDrawOverlays(this)
        tile.state = if (granted) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (granted) null else getString(R.string.tile_needs_permission)
        }
        tile.updateTile()
    }

    /**
     * Starts [intent] and closes the shade.
     *
     * The `Intent` overload is deprecated and throws on API 34+, so the
     * `PendingIntent` form is used there. The deprecated branch is still the
     * only option below 34, where the `PendingIntent` overload does not
     * exist — a tile that silently does nothing on older devices would be
     * worse than a suppressed warning.
     */
    @Suppress("StartActivityAndCollapseDeprecated", "DEPRECATION")
    private fun startTileActivity(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = android.app.PendingIntent.getActivity(
                this,
                0,
                intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                    android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pending)
        } else {
            startActivityAndCollapse(intent)
        }
    }
}
