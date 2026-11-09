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
         * 120px, up from 80 and originally 48. Each step has been toward the
         * same thing: at a small radius the blur destroys the text behind
         * without looking like glass, which is the worst of both. Past about
         * this the backdrop stops being recognisable as the app underneath,
         * which is the cue that tells the user f3tch is floating over their
         * work rather than having replaced it.
         *
         * The compositor does this work, so a wider radius costs f3tch
         * nothing per frame.
         */
        const val BLUR_BEHIND_RADIUS_PX = 120

        /** Blur applied within the panel's own background. */
        const val BACKGROUND_BLUR_RADIUS_PX = 36

        /**
         * Dim applied behind the panel when blur is unavailable. Slightly
         * stronger than the blur path's dim, because dim is then carrying all
         * of the separation on its own.
         */
        /**
         * Lowered from 0.28. Dim and blur were both separating the panel from
         * the backdrop, and doubling up flattened the wallpaper's colour into
         * grey — the thing the blur exists to keep.
         */
        const val DIM_WITH_BLUR = 0.18f
        const val DIM_WITHOUT_BLUR = 0.46f
    }
}
