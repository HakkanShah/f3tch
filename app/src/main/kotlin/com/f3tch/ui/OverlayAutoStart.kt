package com.f3tch.ui

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.f3tch.feature.overlay.OverlayService

/**
 * Starts the overlay service when the screen resumes, if it should be running.
 *
 * ### The bug this fixes
 *
 * Turning the switch on when the permission is missing sent the user to
 * Android's "display over other apps" screen — and that was the end of it.
 * They granted the permission, came back, and nothing started the service.
 * The switch read ON with no bubble anywhere, which is indistinguishable from
 * the feature being broken.
 *
 * Resume is the right trigger because it is exactly when the user returns
 * from that settings screen, and it also covers the service having been
 * killed for memory while the app was backgrounded.
 *
 * `startForegroundService` is only legal from the foreground on Android 12+,
 * so doing this from an `ON_RESUME` callback is also the only safe place for
 * it — a background start throws `ForegroundServiceStartNotAllowedException`.
 */
@Composable
internal fun OverlayAutoStart(enabled: Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentEnabled by rememberUpdatedState(enabled)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            if (!currentEnabled) return@LifecycleEventObserver
            if (!Settings.canDrawOverlays(context)) return@LifecycleEventObserver
            // Idempotent: an already-running service just gets an onStartCommand.
            runCatching { OverlayService.start(context) }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}
