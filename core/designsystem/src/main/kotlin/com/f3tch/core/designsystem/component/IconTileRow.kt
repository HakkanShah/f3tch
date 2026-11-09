package com.f3tch.core.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.designsystem.rememberHaptics

/**
 * One launch target in the "Most used" row.
 *
 * No tinted plate behind the icon. Real launcher icons already carry their own
 * background and their own colour, so a plate underneath produces a badge on a
 * badge; the plate only appears when there is no icon to show and the monogram
 * needs something to sit on.
 */
@Composable
fun F3tchIconTileItem(
    label: String,
    iconBitmap: ImageBitmap?,
    fallbackIcon: ImageVector,
    fallbackTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val haptics = rememberHaptics()

    Column(
        modifier = modifier
            .width(TILE_WIDTH)
            .graphicsLayer {
                val s = if (pressed) PRESSED_SCALE else 1f
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = {
                    haptics.confirm()
                    onClick()
                },
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(ICON_SIZE), contentAlignment = Alignment.Center) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(ICON_SIZE),
                )
            } else {
                F3tchIconTile(icon = fallbackIcon, tint = fallbackTint, size = ICON_SIZE)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = F3tchTextStyles.TileLabel,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The row the tiles sit in.
 *
 * Fixed slots with even spacing rather than a scroller: the point of the row
 * is that the same app is in the same place every time, which a row you can
 * scroll quietly gives up.
 */
@Composable
fun F3tchIconTileRow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) { content() }
}

private val TILE_WIDTH = 62.dp
private val ICON_SIZE = 44.dp
private const val PRESSED_SCALE = 0.94f

/** Fixed, so the panel can size itself without measuring. */
val IconTileRowHeight = 78.dp
