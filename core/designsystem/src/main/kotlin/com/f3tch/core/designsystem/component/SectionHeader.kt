package com.f3tch.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.theme.F3tchTextStyles

/**
 * Category label above a group of results.
 *
 * This header is the only place the category is named. Rows used to repeat it
 * — a right-hand rail reading "Files, Files, Files" — which was noise, and
 * the alternative of tinting every row's icon plate turned the panel muddy.
 * Saying it once, in the category's own colour, does both jobs with one mark.
 *
 * Letterspaced small text rather than an uppercase transform: forcing
 * uppercase breaks languages that have no case distinction and mangles proper
 * nouns, and screen readers read it as an initialism.
 */
@Composable
fun F3tchSectionHeader(
    label: String,
    modifier: Modifier = Modifier,
    trailingLabel: String? = null,
    tint: Color? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(HEADER_HEIGHT)
            // Matches the result rows' inset plus their icon alignment, so a
            // header sits directly above the column of icons it labels.
            .padding(start = HEADER_INSET, end = HEADER_INSET, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = F3tchTextStyles.SectionLabel,
            color = tint ?: MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (trailingLabel != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailingLabel,
                style = F3tchTextStyles.SectionLabel,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}

private val HEADER_HEIGHT = 30.dp

/** Must equal the rows' inset, or the left edge of the list goes ragged. */
private val HEADER_INSET = 16.dp

val SectionHeaderHeight = HEADER_HEIGHT
