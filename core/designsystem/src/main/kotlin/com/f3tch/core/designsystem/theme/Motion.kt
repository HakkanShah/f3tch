package com.f3tch.core.designsystem.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

/**
 * Every animation in f3tch, in one place.
 *
 * All springs, no durations. A spring is defined by where it ends up and how
 * it gets there, so an interruption mid-flight — which is the normal case when
 * someone is dragging a bubble or typing fast — resolves from the current
 * velocity instead of snapping or restarting. Duration-based curves cannot do
 * that, and the seam is visible.
 *
 * Damping ratios are all at or just under 1.0. Nothing in f3tch overshoots:
 * a search overlay that bounces reads as a toy, and on the bubble an overshoot
 * would fight the user's own finger.
 */
object F3tchMotion {

    /** Panel enter/exit. Fast enough to feel immediate, slow enough to track. */
    val Panel: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 420f,
    )

    /** Panel size/offset changes, e.g. the keyboard opening. */
    val PanelOffset: FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = 0.9f,
        stiffness = 500f,
    )

    /**
     * Bubble settling onto an edge after a fling.
     *
     * Critically damped and stiff: the bubble should arrive, not wobble. This
     * is the one animation the user is physically holding onto, so any
     * elasticity reads as lag.
     */
    val BubbleSettle: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 1.0f,
        stiffness = 700f,
    )

    /** Result rows appearing as a query resolves. */
    val Content: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 1.0f,
        stiffness = Spring.StiffnessMediumLow,
    )

    val ContentDp: FiniteAnimationSpec<Dp> = spring(
        dampingRatio = 1.0f,
        stiffness = Spring.StiffnessMediumLow,
    )

    /** Press feedback. Stiff and tight; anything slower feels unresponsive. */
    val Press: FiniteAnimationSpec<Float> = spring(
        dampingRatio = 1.0f,
        stiffness = 1400f,
    )

    /** Scale a row shrinks to while pressed. Subtle on purpose. */
    const val PressedScale = 0.978f
}
