package com.f3tch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.theme.F3tchTextStyles

/**
 * Shared building blocks for the settings list.
 *
 * One row type and one group container, so spacing, type scale and switch
 * styling cannot drift between sections — which is exactly what happened when
 * every row was built inline at its call site.
 */

/** A grouped card. Rows inside share one background and one rounded edge. */
@Composable
internal fun SettingsGroup(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        content()
    }
}

@Composable
internal fun SettingRow(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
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
            // 56dp keeps every row above the comfortable-tap threshold even
            // when it has no subtitle.
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = F3tchTextStyles.SettingTitle,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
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
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    /*
                     * Monochrome, deliberately.
                     *
                     * An accent-coloured switch looks fine in isolation and
                     * terrible in a list: with six sources enabled the screen
                     * became a column of identical amber pills, which is the
                     * same failure as the blue it replaced — the accent stops
                     * meaning anything when it is everywhere.
                     *
                     * So "on" is signalled by contrast (a near-white track)
                     * rather than by hue, and the amber is reserved for the
                     * three places where it carries information: the caret,
                     * the focus ring, and a selected chip.
                     */
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        checkedTrackColor = MaterialTheme.colorScheme.onSurface,
                        checkedBorderColor = MaterialTheme.colorScheme.onSurface,
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    ),
                )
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
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Hairline between rows inside a group, inset to align with the text. */
@Composable
internal fun RowDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

/** Section label above a group. */
@Composable
internal fun SettingsSectionLabel(text: String) {
    Text(
        text = text,
        style = F3tchTextStyles.SectionLabel,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 28.dp, end = 20.dp, top = 18.dp, bottom = 7.dp),
    )
}
