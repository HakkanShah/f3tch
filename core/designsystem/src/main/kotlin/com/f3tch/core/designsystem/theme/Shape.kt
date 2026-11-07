package com.f3tch.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Corner radii.
 *
 * Larger and softer than the first pass, following the direction Material 3
 * Expressive took in 2025: bigger, more confident shapes rather than the
 * cautious 12-16dp of classic Material. A 24dp card on a phone reads as a
 * deliberate surface; a 16dp one reads as a generic container.
 *
 * The search field is a full pill because it is the hero control on every
 * screen, and a pill is unambiguous about being an input you type into.
 */
internal val F3tchShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

object F3tchRadius {
    /** Grouped cards on the settings and result screens. */
    val Card = 24.dp

    /** The floating overlay panel. Matches the system's own surfaces. */
    val Panel = 28.dp

    /** Leading icon containers. */
    val IconTile = 13.dp

    val Row = 18.dp
    val Chip = 20.dp
    val Bubble = 26.dp
}
