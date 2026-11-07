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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.theme.F3tchRadius
import com.f3tch.core.designsystem.theme.F3tchTextStyles

/**
 * One row in the result list.
 *
 * ### Why the press feedback is drawn this way
 *
 * The scale-down on press is driven by reading [MutableInteractionSource]
 * directly into a `graphicsLayer` block rather than by an `animateFloatAsState`
 * that feeds a `Modifier.scale`. The former keeps the change in the draw phase;
 * the latter would invalidate layout for the row — and therefore relayout the
 * list — 60 times a second while a finger is down.
 *
 * ### Parameters
 *
 * Everything is a primitive or an already-stable type, and the icon arrives as
 * a resolved [ImageBitmap] rather than a package name to look up. Rows must be
 * cheap: a query repaints all of them.
 */
@Composable
fun F3tchResultRow(
    title: String,
    subtitle: String?,
    fallbackIcon: ImageVector,
    fallbackTint: Color,
    iconBitmap: ImageBitmap?,
    monogram: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .graphicsLayer {
                val s = if (pressed) PRESSED_SCALE else 1f
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(F3tchRadius.Row))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
            )
            .padding(horizontal = RESULT_INSET),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(ICON_SLOT),
            contentAlignment = Alignment.Center,
        ) {
            when {
                iconBitmap != null -> Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(ICON_SIZE),
                )

                monogram != null -> Box(
                    modifier = Modifier
                        .size(ICON_SIZE)
                        .clip(RoundedCornerShape(50))
                        .background(colors.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = monogram,
                        style = F3tchTextStyles.Monogram,
                        color = colors.onSecondaryContainer,
                    )
                }

                // A tinted tile, not a bare glyph. Without it a row with no
                // app icon has nothing on its left and the column of results
                // loses its alignment anchor.
                else -> F3tchIconTile(
                    icon = fallbackIcon,
                    tint = fallbackTint,
                    size = ICON_SLOT,
                )
            }
        }

        Spacer(Modifier.width(11.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = F3tchTextStyles.ResultTitle,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    text = subtitle,
                    style = F3tchTextStyles.ResultMeta,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

/**
 * 52dp, down from 58dp. The list is scanned, not read: at 58dp with a 2dp gap
 * the rows drifted apart and the group stopped reading as one list.
 */
private val ROW_HEIGHT = 56.dp
// Slot equals icon size: a larger slot centres the glyph and pushes it away
// from the section header above, which is what made the left edge ragged.
private val ICON_SLOT = 38.dp
private val ICON_SIZE = 30.dp

/**
 * Rows and section headers share this inset, so every icon lines up under the
 * header above it. They did not before, and the ragged left edge was a large
 * part of why the list looked unfinished.
 */
internal val RESULT_INSET = 12.dp
private const val PRESSED_SCALE = 0.978f

/** Fixed row height, so the panel can compute its own height without measuring. */
val ResultRowHeight = ROW_HEIGHT
