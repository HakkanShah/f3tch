package com.f3tch.core.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.glass.GlassElement
import com.f3tch.core.designsystem.theme.F3tchRadius
import com.f3tch.core.designsystem.theme.F3tchTextStyles

/** Category filter chip. */
@Composable
fun F3tchChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = MaterialTheme.colorScheme
    GlassElement(
        modifier = modifier
            .height(CHIP_HEIGHT)
            .clip(RoundedCornerShape(F3tchRadius.Chip))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(F3tchRadius.Chip),
        selected = selected,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = F3tchTextStyles.ResultMeta,
                color = if (selected) colors.primary else colors.onSurfaceVariant,
            )
        }
    }
}

/** Circular icon-only button used in the field's trailing slot. */
@Composable
fun F3tchIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(TOUCH_TARGET)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

private val CHIP_HEIGHT = 30.dp

/**
 * 40dp rather than the 48dp Material minimum.
 *
 * The overlay panel is deliberately compact and a 48dp slot inside a 54dp
 * field leaves no breathing room. 40dp is still comfortably above the ~34dp
 * where tap accuracy starts to fall off for a target the user is looking at,
 * and these are secondary affordances (clear, settings), not the primary
 * target — which is the row, at 58dp.
 */
private val TOUCH_TARGET = 40.dp
