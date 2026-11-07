package com.f3tch.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.theme.F3tchRadius

/**
 * A tinted rounded-square holding a leading icon.
 *
 * ### Why this one component carries most of the redesign
 *
 * The previous screens were text in rows. Technically fine, visually a
 * wireframe — nothing gave the eye a place to land, and every row looked
 * identical from a metre away. A tinted tile per row is what every settings
 * UI worth copying does (iOS, Google's own), and it does three jobs at once:
 * it gives each row a fixed visual anchor, it makes categories recognisable
 * without reading, and it is where colour enters the design without colouring
 * the controls.
 *
 * The tint is the icon colour at [BACKGROUND_ALPHA]. Deriving the background
 * from the foreground rather than listing both means a new category needs one
 * colour, and the pair can never drift out of harmony.
 */
@Composable
fun F3tchIconTile(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = TILE_SIZE,
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(F3tchRadius.IconTile))
            .background(tint.copy(alpha = BACKGROUND_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size * ICON_RATIO),
        )
    }
}

/** Neutral variant, for rows that should not claim a category colour. */
@Composable
fun F3tchIconTileNeutral(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = TILE_SIZE,
) {
    val onSurface = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(F3tchRadius.IconTile))
            .background(onSurface.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = onSurface.copy(alpha = 0.72f),
            modifier = Modifier.size(size * ICON_RATIO),
        )
    }
}

private val TILE_SIZE = 38.dp

/**
 * 0.52 of the tile. Much larger and the glyph crowds the corners; much
 * smaller and the tile reads as an empty swatch with a dot in it.
 */
private const val ICON_RATIO = 0.52f

/**
 * Low enough that the tile never competes with the text beside it, high
 * enough to be clearly a colour rather than a grey smudge on a black page.
 */
private const val BACKGROUND_ALPHA = 0.16f
