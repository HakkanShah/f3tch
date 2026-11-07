package com.f3tch.feature.overlay

import android.app.Activity
import android.os.Bundle
import android.provider.Settings

/**
 * Invisible, no-history activity that toggles the panel and finishes.
 *
 * ### Why an activity at all
 *
 * Several system entry points — a Quick Settings tile on older versions, a
 * launcher shortcut, an assist gesture — can only start an `Activity`, not a
 * `Service`. And since Android 10, a background process cannot start an
 * activity at all, which is what makes the trampoline necessary rather than
 * merely convenient: the system starts *this*, and it starts the service.
 *
 * It has no UI, no history and no task affinity, so it never appears in
 * Recents and never flashes a window.
 */
class OverlayTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Settings.canDrawOverlays(this)) {
            OverlayService.toggle(this)
        } else {
            // Without the permission there is nothing to toggle; send the user
            // to the one screen that can grant it.
            startActivity(
                android.content.Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.fromParts("package", packageName, null),
                ),
            )
        }
        finish()
        // No transition: the point is that nothing visible happens here.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        } else {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
    }
}
