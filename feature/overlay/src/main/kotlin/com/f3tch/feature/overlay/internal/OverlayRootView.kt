package com.f3tch.feature.overlay.internal

import android.annotation.SuppressLint
import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * Root container for the panel window.
 *
 * A plain `FrameLayout` cannot do the two things a floating panel needs, both
 * of which are normally an `Activity`'s job:
 *
 *  * **Back.** There is no `Activity` to deliver a back press to and no
 *    `OnBackInvokedDispatcher` on a `WindowManager`-added window, so back has
 *    to be caught in `dispatchKeyEvent`. It is intercepted on `ACTION_UP`
 *    rather than `ACTION_DOWN` so that a long-press-back (which some launchers
 *    bind) does not fire the dismiss twice.
 *  * **Touch outside.** With `FLAG_WATCH_OUTSIDE_TOUCH` set on the window, a
 *    tap anywhere else on screen arrives here as `ACTION_OUTSIDE`. That is the
 *    only way a non-focusable-modal overlay learns the user tapped away.
 */
@SuppressLint("ViewConstructor")
internal class OverlayRootView(
    context: Context,
    private val onDismissRequest: () -> Unit,
) : FrameLayout(context) {

    /** Set false while hidden so a stray event cannot re-trigger dismissal. */
    var dismissEnabled: Boolean = true

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && dismissEnabled) {
                onDismissRequest()
            }
            // Consume both down and up: letting the down through would deliver
            // back to whatever app is behind the overlay.
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_OUTSIDE && dismissEnabled) {
            onDismissRequest()
            return true
        }
        return super.onTouchEvent(event)
    }
}
