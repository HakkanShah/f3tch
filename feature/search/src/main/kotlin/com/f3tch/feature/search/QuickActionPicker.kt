package com.f3tch.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.icon.F3tchIcons
import com.f3tch.core.designsystem.rememberHaptics
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.designsystem.theme.F3tchTints
import com.f3tch.sources.actions.QuickAction

/**
 * Replaces one quick-action slot.
 *
 * ### Why this is drawn inside the panel rather than as a dialog
 *
 * The overlay is its own window, added by a service. A Compose `Dialog` would
 * add a second one on top of it, which on an overlay means a second set of
 * focus and dismissal rules to get wrong and a real chance of leaving a
 * stranded window behind when the service stops. Swapping the panel's body
 * for a chooser has neither problem, and the panel is already the surface the
 * user is looking at.
 *
 * ### Unavailable actions are listed, not hidden
 *
 * Several of these are `performGlobalAction` calls that only work while the
 * accessibility service is bound. Omitting them silently would leave the user
 * hunting for a screenshot tile with no way to learn why it is missing, so
 * they are shown greyed with the reason.
 */
@Composable
internal fun QuickActionPicker(
    slotLabel: String,
    catalogue: List<QuickAction>,
    inUse: Set<String>,
    serviceBound: Boolean,
    onPick: (QuickAction) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Replace “$slotLabel”",
                    style = F3tchTextStyles.ResultTitle,
                    color = colors.onSurface,
                )
                Text(
                    text = "Pick what goes in this slot",
                    style = F3tchTextStyles.ResultMeta,
                    color = colors.onSurfaceVariant,
                )
            }
            TextButton(onClick = onCancel) {
                Text("Cancel", style = F3tchTextStyles.ResultMeta)
            }
        }

        Spacer(Modifier.height(4.dp))

        LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
            items(catalogue, key = { it.id }) { action ->
                val blocked = action.needsService && !serviceBound
                val already = action.id in inUse
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (blocked) {
                                Modifier
                            } else {
                                Modifier.clickable {
                                    haptics.confirm()
                                    onPick(action)
                                }
                            },
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                F3tchTints.Amber.copy(alpha = if (blocked) 0.06f else 0.16f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = F3tchIcons.forName(action.icon),
                            contentDescription = null,
                            tint = F3tchTints.Amber.copy(alpha = if (blocked) 0.4f else 1f),
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = action.label,
                            style = F3tchTextStyles.ResultTitle,
                            color = colors.onSurface.copy(alpha = if (blocked) 0.45f else 1f),
                        )
                        if (blocked) {
                            Text(
                                text = "Needs accessibility access",
                                style = F3tchTextStyles.ResultMeta,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    // Already on the row somewhere else. Still selectable —
                    // picking it moves it here rather than being refused,
                    // which is what a drag would have done.
                    if (already) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Already on the row",
                            tint = colors.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }
    }
}
