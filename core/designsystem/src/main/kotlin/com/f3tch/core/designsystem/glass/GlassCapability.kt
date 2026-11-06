package com.f3tch.core.designsystem.glass

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import androidx.core.content.getSystemService

/**
 * Whether this device can actually blur what is behind a window, right now.
 *
 * Cross-window blur is not a static capability. Android gates it on three
 * independent things, all of which can change while f3tch is running:
 *
 *  * API level — `blurBehindRadius` only does anything from API 31;
 *  * the device/compositor — `isCrossWindowBlurEnabled()` is false on hardware
 *    that cannot afford it, and on emulators;
 *  * **battery saver**, which disables blur system-wide the moment it engages.
 *
 * So f3tch asks, rather than assuming, and re-asks via
 * [WindowManager.addCrossWindowBlurEnabledListener]. The alternative — applying
 * a blur radius and hoping — gives a transparent panel with unreadable text
 * over whatever app happens to be underneath.
 */
class GlassCapability(private val context: Context) {

    private val windowManager: WindowManager? = context.getSystemService()
    private val powerManager: PowerManager? = context.getSystemService()

    /** True when a `blurBehindRadius` on a window will actually be honoured. */
    fun isBlurAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val wm = windowManager ?: return false
        if (!wm.isCrossWindowBlurEnabled) return false
        // Battery saver is already covered by isCrossWindowBlurEnabled on most
        // builds, but checking directly also catches the OEM power modes that
        // forget to report it.
        if (powerManager?.isPowerSaveMode == true) return false
        return true
    }

    /**
     * Registers for blur availability changes; returns a function that
     * unregisters. A no-op below API 31.
     */
    fun observeBlurAvailability(onChanged: (Boolean) -> Unit): () -> Unit {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            onChanged(false)
            return {}
        }
        val wm = windowManager ?: run {
            onChanged(false)
            return {}
        }
        val listener = java.util.function.Consumer<Boolean> { enabled ->
            onChanged(enabled && powerManager?.isPowerSaveMode != true)
        }
        wm.addCrossWindowBlurEnabledListener(listener)
        return { wm.removeCrossWindowBlurEnabledListener(listener) }
    }

    companion object {
        /**
         * Backdrop blur radius, in px.
         *
         * 48px is roughly where text behind the panel stops being legible as
         * text while the colour and luminance of the wallpaper still read
         * through — which is the entire point. Going much higher costs GPU
         * time for an effect no one can distinguish.
         */
        const val BLUR_BEHIND_RADIUS_PX = 48

        /** Blur applied within the panel's own background. */
        const val BACKGROUND_BLUR_RADIUS_PX = 36

        /**
         * Dim applied behind the panel when blur is unavailable. Slightly
         * stronger than the blur path's dim, because dim is then carrying all
         * of the separation on its own.
         */
        const val DIM_WITH_BLUR = 0.22f
        const val DIM_WITHOUT_BLUR = 0.46f
    }
}
