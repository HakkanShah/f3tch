package com.f3tch.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Whether touch feedback is on, as a composition local.
 *
 * A local rather than a parameter threaded through every component: the
 * answer is the same for the whole tree and changes about once in an app's
 * lifetime, and passing it down by hand would mean every new component
 * silently defaults to no feedback by forgetting to.
 *
 * Defaults to true so a component used outside a provider — a preview, a
 * render test — still behaves the way it will in the app.
 */
val LocalHapticsEnabled = staticCompositionLocalOf { true }

/**
 * Fires [type] unless the user has turned feedback off.
 *
 * Confined to one place so the setting cannot be honoured in some components
 * and ignored in others, which is exactly what had happened: the bubble
 * vibrated on long-press while the preference that was meant to control it
 * had never been read anywhere.
 */
@Composable
@ReadOnlyComposable
fun rememberHaptics(): F3tchHaptics =
    F3tchHaptics(LocalHapticFeedback.current, LocalHapticsEnabled.current)

@JvmInline
value class F3tchHapticsHolder(val value: Pair<HapticFeedback, Boolean>)

class F3tchHaptics(
    private val feedback: HapticFeedback,
    private val enabled: Boolean,
) {
    /**
     * For committing to something: opening a result, choosing a tab.
     *
     * Deliberately the light confirm rather than a long press: the gesture is
     * a tap, and a heavy response to a light touch reads as a mistake.
     */
    fun confirm() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.Confirm)
    }

    /** For a gesture that has reached a limit or snapped into place. */
    fun segmentTick() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    fun longPress() {
        if (enabled) feedback.performHapticFeedback(HapticFeedbackType.LongPress)
    }
}
