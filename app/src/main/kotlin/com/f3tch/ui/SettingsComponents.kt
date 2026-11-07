package com.f3tch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.component.F3tchIconTile
import com.f3tch.core.designsystem.theme.F3tchRadius
import com.f3tch.core.designsystem.theme.F3tchTextStyles

/**
 * Building blocks for the settings list.
 *
 * ### The hairline is the whole trick
 *
 * On a true-black page, a card distinguished only by a lighter fill reads as
 * a grey rectangle floating in a void — which is exactly how the first
 * version looked. A 1dp border at ~7% white costs nothing and is what makes
 * the same rectangle read as a *card*. Every container here gets one, and the
 * fill stays close to the page so the border does the work rather than a big
 * lightness jump.
 *
 * ### One row type
 *
 * Every setting goes through [SettingRow], so padding, type scale and switch
 * styling cannot drift. Building rows inline at each call site is what made
 * the first version's rhythm uneven.
 */

/** Hairline used by every container on this screen. */
internal val HairlineAlpha = 0.07f

/** Horizontal gutter. Everything on the screen aligns to this. */
internal val Gutter = 16.dp

/** Inset for row content, and therefore where dividers start. */
internal val RowInset = 16.dp

@Composable
internal fun SettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(F3tchRadius.Card)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Gutter)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = HairlineAlpha), shape),
    ) {
        content()
    }
}

@Composable
internal fun SettingRow(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    checked: Boolean? = null,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    showChevron: Boolean = false,
    trailingText: String? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 62.dp)
            .padding(horizontal = RowInset, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null && iconTint != null) {
            F3tchIconTile(icon = icon, tint = iconTint)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = F3tchTextStyles.SettingTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = F3tchTextStyles.ResultMeta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 3,
                )
            }
        }

        when {
            checked != null && onCheckedChange != null -> {
                Spacer(Modifier.width(14.dp))
                F3tchSwitch(checked = checked, onCheckedChange = onCheckedChange)
            }

            trailingText != null -> {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = trailingText,
                    style = F3tchTextStyles.ResultMeta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            showChevron -> {
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Hairline between rows.
 *
 * Inset to [RowInset] so it starts where the text starts — a divider running
 * the full card width cuts the card in half instead of separating its rows.
 */
@Composable
internal fun RowDivider(inset: androidx.compose.ui.unit.Dp = RowInset + 38.dp + 14.dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = inset)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = HairlineAlpha)),
    )
}

/**
 * Section label.
 *
 * Sits close to the group it labels and far from the one above, so the label
 * reads as belonging to what follows. Even spacing on both sides — the first
 * version's mistake — makes a list look like it has no groups at all.
 */
@Composable
internal fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        style = F3tchTextStyles.SectionLabel,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
        modifier = Modifier.padding(
            start = Gutter + 6.dp,
            end = Gutter,
            top = 28.dp,
            bottom = 10.dp,
        ),
    )
}

/**
 * The app's switch.
 *
 * Monochrome, deliberately. An accent-coloured switch looks fine alone and
 * terrible in a list: six enabled sources became a column of identical amber
 * pills, which is the same failure as the blue it replaced — an accent
 * everywhere means nothing. "On" is signalled by contrast; the accent is kept
 * for the caret, the focus ring and a selected chip.
 *
 * Extracted so the settings rows and the source grid cannot drift apart: two
 * switch styles on one screen reads as two different apps.
 */
@Composable
internal fun F3tchSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            // Not pure white. At full strength the track was the brightest
            // thing on screen and pulled the eye off the label it belongs to.
            checkedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
    )
}
