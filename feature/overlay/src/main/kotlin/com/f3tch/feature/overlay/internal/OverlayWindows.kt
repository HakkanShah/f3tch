package com.f3tch.feature.overlay.internal

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.core.content.getSystemService
import com.f3tch.core.designsystem.glass.GlassCapability

/**
 * Builds and mutates the two overlay windows.
 *
 * Kept apart from the service because window flags are where a floating UI
 * actually succeeds or fails, and they deserve to be read in one place.
 *
 * ### The bubble window
 *
 * `FLAG_NOT_FOCUSABLE` — the bubble must never take focus, or typing in the
 * app underneath would stop working the moment f3tch started.
 *
 * `FLAG_NOT_TOUCH_MODAL` — touches outside the bubble's own bounds go to
 * whatever is underneath. Without it a 52dp bubble would swallow the whole
 * screen's input.
 *
 * `FLAG_LAYOUT_NO_LIMITS` — lets the bubble sit over the status and navigation
 * bars, which is where users park it.
 *
 * ### The panel window
 *
 * Focusable (no `NOT_FOCUSABLE`), because it contains a text field and an
 * unfocusable window gets no IME. That is the whole reason the panel is a
 * separate window from the bubble rather than one window that grows: a single
 * window cannot be both non-focusable while idle and focusable while typing
 * without being removed and re-added, which drops the composition.
 *
 * `FLAG_WATCH_OUTSIDE_TOUCH` with `NOT_TOUCH_MODAL` — the panel is dismissable
 * by tapping away, but a tap away still reaches the app underneath.
 *
 * `SOFT_INPUT_ADJUST_RESIZE` — the panel is anchored to the bottom, so the
 * window has to shrink when the keyboard appears rather than being panned
 * off-screen.
 */
internal class OverlayWindows(
    private val context: Context,
    private val glassCapability: GlassCapability,
) {
    private val windowManager: WindowManager? = context.getSystemService()

    val isAvailable: Boolean get() = windowManager != null

    @Suppress("DEPRECATION")
    private val overlayType: Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }

    fun bubbleParams(x: Int, y: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams().apply {
            type = overlayType
            format = PixelFormat.TRANSLUCENT
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            width = WindowManager.LayoutParams.WRAP_CONTENT
            height = WindowManager.LayoutParams.WRAP_CONTENT
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
            // Hardware acceleration keeps the bubble's draw off the CPU while
            // it is being dragged.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags = flags or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            }
        }

    /**
     * Panel params.
     *
     * @param interactive false produces a parked, 1×1, untouchable window.
     *   Keeping the panel attached but parked between uses is what makes the
     *   second and subsequent opens instant: the Compose composition and the
     *   whole view tree survive, so showing it is a params update rather than
     *   an attach plus a fresh composition.
     */
    /**
     * Whether to set `FLAG_SECURE` on the panel. Driven by the user setting
     * and applied on every params update, so toggling it takes effect on the
     * next open without restarting the service.
     */
    @Volatile
    var hideFromCapture: Boolean = true

    fun panelParams(interactive: Boolean): WindowManager.LayoutParams =
        WindowManager.LayoutParams().apply {
            type = overlayType
            format = PixelFormat.TRANSLUCENT
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL

            if (interactive) {
                width = WindowManager.LayoutParams.MATCH_PARENT
                height = WindowManager.LayoutParams.WRAP_CONTENT
                flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                if (hideFromCapture) {
                    // Excludes the window from screenshots, screen recording
                    // and screen sharing. The panel shows personal content
                    // over other apps, so capture is a leak path the user
                    // cannot see.
                    flags = flags or WindowManager.LayoutParams.FLAG_SECURE
                }
                applyGlass(this)
            } else {
                width = 1
                height = 1
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                dimAmount = 0f
            }
        }

    /**
     * Applies real backdrop blur when the platform will honour it.
     *
     * `blurBehindRadius` is the API that blurs *what is behind the window* —
     * the app the user is looking at. That is the liquid-glass effect, and it
     * is done by the compositor, so it costs f3tch nothing per frame. When it
     * is unavailable the dim is raised instead, because translucency without
     * blur is just unreadable text over someone else's content.
     */
    fun applyGlass(params: WindowManager.LayoutParams) {
        val blurAvailable = glassCapability.isBlurAvailable()
        if (blurAvailable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            params.blurBehindRadius = GlassCapability.BLUR_BEHIND_RADIUS_PX
            params.dimAmount = GlassCapability.DIM_WITH_BLUR
        } else {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.blurBehindRadius = 0
            }
            params.dimAmount = GlassCapability.DIM_WITHOUT_BLUR
        }
    }

    fun isBlurActive(): Boolean = glassCapability.isBlurAvailable()

    fun add(view: View, params: WindowManager.LayoutParams): Boolean =
        runCatching { windowManager?.addView(view, params); true }.getOrDefault(false)

    fun update(view: View, params: WindowManager.LayoutParams) {
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    fun remove(view: View) {
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    /**
     * Area the bubble may occupy: the display minus system bar insets.
     *
     * Read from the window metrics rather than `DisplayMetrics` so it is
     * correct on foldables and in multi-window, where the legacy API reports
     * the physical display rather than the app's actual bounds.
     */
    fun usableBounds(): RectF {
        val wm = windowManager ?: return RectF()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            val b = metrics.bounds
            RectF(
                (b.left + insets.left).toFloat(),
                (b.top + insets.top).toFloat(),
                (b.right - insets.right).toFloat(),
                (b.bottom - insets.bottom).toFloat(),
            )
        } else {
            @Suppress("DEPRECATION")
            val display = wm.defaultDisplay
            @Suppress("DEPRECATION")
            val size = android.graphics.Point().also { display.getSize(it) }
            RectF(0f, 0f, size.x.toFloat(), size.y.toFloat())
        }
    }
}
