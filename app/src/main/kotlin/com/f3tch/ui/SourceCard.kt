package com.f3tch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.sp

/**
 * One indexable source, as a card in the two-column grid.
 *
 * ### Why a grid rather than the list this replaced
 *
 * There are eleven sources. As full-width rows they ran well past a screen,
 * so the page read as an undifferentiated column of switches and the user had
 * to scroll to learn what f3tch could even index. Two columns fit the whole
 * set in roughly one screen, which turns the section from a settings list
 * into something closer to a status board — the question people actually
 * bring to this screen is "what is on and how much has it found", and that is
 * now answerable at a glance.
 *
 * Cards are a fixed height so the grid stays on a regular baseline whatever
 * each subtitle says, and so a subtitle that grows (a count going from 85 to
 * 4,266) cannot reflow its neighbour.
 */
@Composable
internal fun SourceCard(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)

    Column(
        modifier = modifier
            .height(CARD_HEIGHT)
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(1.dp, colors.onSurface.copy(alpha = 0.07f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(iconTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = iconTint, modifier = Modifier.size(19.dp))
            }

            Spacer(Modifier.weight(1f))

            when {
                checked != null && onCheckedChange != null ->
                    // Scaled down. A Material switch is sized for a
                    // full-width row; at that size in a half-width card it
                    // outweighed the icon and the title, so the grid read as
                    // a wall of switches with labels attached rather than as
                    // sources with a state.
                    F3tchSwitch(
                        checked = checked,
                        onCheckedChange = onCheckedChange,
                        modifier = Modifier.scale(SWITCH_SCALE),
                    )

                onClick != null -> Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Column {
            // Two lines. At half width "Documents & folders" and "Settings
            // & actions" both ran out of room on one, and a card whose title
            // reads "Documents & fold..." has lost the word that identified
            // it.
            Text(
                text = title,
                style = F3tchTextStyles.SettingTitle,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 19.sp,
            )
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    text = subtitle,
                    style = F3tchTextStyles.ResultMeta,
                    color = colors.onSurfaceVariant,
                    // Two lines: several subtitles are a sentence, not a
                    // count, and truncating them to one loses the verb.
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A row of the grid. Takes one or two cards and keeps the columns even. */
@Composable
internal fun SourceGridRow(
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        content(Modifier.weight(1f))
    }
}

/** Fills the odd slot when a row has one card, so the last card is not wide. */
@Composable
internal fun SourceGridSpacer(modifier: Modifier = Modifier) {
    Spacer(modifier.width(0.dp))
}

/**
 * Tall enough for an icon row plus two lines of subtitle, and fixed so the
 * grid keeps a regular baseline no matter what any one card says.
 */
private val CARD_HEIGHT = 112.dp

/** See the note at the call site. */
private const val SWITCH_SCALE = 0.8f
