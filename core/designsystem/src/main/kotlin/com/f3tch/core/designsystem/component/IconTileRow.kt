package com.f3tch.core.designsystem.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.PaddingValues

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
    onLongClick: (() -> Unit)? = null,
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
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onLongClick = onLongClick?.let {
                    {
                        haptics.longPress()
                        it()
                    }
                },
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
 * The row the tiles sit in: a horizontal scroller.
 *
 * This was a fixed four-slot row, on the reasoning that the same app staying
 * in the same place every time is what makes it hittable without looking.
 * That argument still holds for the first four — and it survives, because
 * the row never reorders while it is on screen and the ranking is by open
 * count rather than recency, so position is stable across opens too.
 *
 * What it did not justify was *hiding* the rest. A phone has far more than
 * four apps worth reaching for, and the ones ranked fifth through twelfth
 * were being thrown away to protect a muscle-memory argument that only ever
 * applied to the leftmost few. Scrolling costs nothing to the user who never
 * does it.
 *
 * `LazyRow` rather than a `Row` in a scroller: the overflow is composed only
 * when it is scrolled to, which matters because each tile resolves an app
 * icon.
 */
@Composable
fun F3tchIconTileRow(
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        // Start matches the section header above it, so the first tile and
        // the word naming it share a left edge. End is deliberately larger:
        // at an equal inset the last tile sat flush against the panel edge
        // and read as clipped by accident rather than as a row that
        // continues, and there was nowhere for the eye to rest.
        contentPadding = PaddingValues(start = 16.dp, end = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
        content = content,
    )
}

private val TILE_WIDTH = 66.dp
private val ICON_SIZE = 46.dp
private const val PRESSED_SCALE = 0.94f

/** Fixed, so the panel can size itself without measuring. */
val IconTileRowHeight = 84.dp
