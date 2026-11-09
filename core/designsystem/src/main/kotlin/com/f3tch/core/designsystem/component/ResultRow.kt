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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.theme.F3tchRadius
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.designsystem.rememberHaptics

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
    // Opening a result is the app's one committing action, and the overlay
    // usually disappears as it happens — so without a tick there is a moment
    // where the user cannot tell whether the tap registered.
    val haptics = rememberHaptics()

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
            // combinedClickable, because onLongClick had been a parameter of
            // this component since it was written and was never wired to
            // anything: every caller passing one got silence.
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

                // A bare tinted glyph, not a filled tile. The slot is a fixed
                // width, so the column of icons stays aligned without one, and
                // four tinted plates stacked up read as mud rather than as
                // categories. The category's colour is stated once, by the
                // section header above; here it is only a hint.
                else -> Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = fallbackTint,
                    // Leading, not centred: the glyph is 10dp narrower than an
                    // app icon, and centring it in the shared slot left it
                    // hanging 5dp right of the header that labels the column.
                    modifier = Modifier.size(GLYPH_SIZE).align(Alignment.CenterStart),
                )
            }
        }

        Spacer(Modifier.width(14.dp))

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
 * 52dp. Down from 56dp now that the icon plate is gone and the row no longer
 * has to be tall enough to contain one, and still comfortably above the 48dp
 * minimum hit target. The list is scanned rather than read, so every dp of
 * height is a result pushed off the screen.
 */
private val ROW_HEIGHT = 52.dp

/**
 * The slot is sized for a real launcher icon. A built-in glyph draws smaller
 * inside it — a 26dp line glyph next to a 26dp full-bleed app icon reads as
 * much heavier than it is.
 */
private val ICON_SLOT = 28.dp
private val ICON_SIZE = 26.dp
private val GLYPH_SIZE = 18.dp

/**
 * Rows and section headers share this inset, so every icon lines up under the
 * header above it. They did not before, and the ragged left edge was a large
 * part of why the list looked unfinished.
 */
internal val RESULT_INSET = 16.dp
private const val PRESSED_SCALE = 0.978f

/** Fixed row height, so the panel can compute its own height without measuring. */
val ResultRowHeight = ROW_HEIGHT
