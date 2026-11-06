package com.f3tch.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Corner radii.
 *
 * Generous but not pill-shaped. The panel's 28dp matches the radius Android
 * itself uses for system surfaces, so the overlay sits in the OS rather than
 * on top of it. Rows are 16dp — enough to read as separate cards against
 * glass, not so much that they look like buttons.
 */
internal val F3tchShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

object F3tchRadius {
    val Panel = 28.dp
    val Row = 16.dp
    val Field = 20.dp
    val Chip = 10.dp
    val Bubble = 26.dp
}
