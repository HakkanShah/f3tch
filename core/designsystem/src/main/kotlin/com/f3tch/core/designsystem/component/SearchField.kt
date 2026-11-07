package com.f3tch.core.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.theme.F3tchTextStyles

/**
 * The unified search field.
 *
 * ### Built on BasicTextField on purpose
 *
 * Material's text fields bring a decoration box with animated label
 * transitions, container colour animations and an indicator line, all of
 * which recompose on focus and on every value change. On a surface that runs
 * a query per keystroke, owning the decoration is cheaper and gives exact
 * control over the thing that matters most visually here.
 *
 * ### Why it has a border
 *
 * The first version was fill-only, and on a near-black page a dark fill with
 * no edge reads as an empty slab rather than as somewhere you can type. A
 * hairline gives it an edge; the border going amber on focus is the clearest
 * possible "this is where your keystrokes land", and it is the one place in
 * the app where the accent appears continuously.
 *
 * Takes [TextFieldValue] rather than a `String` so the caller controls the
 * caret — accepting a suggestion has to put it at the end, which a
 * `String`-based field cannot express.
 */
@Composable
fun F3tchSearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Search apps, files, people…",
    focusRequester: FocusRequester? = null,
    onClear: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(FIELD_RADIUS)

    val borderColor by animateColorAsState(
        targetValue = if (focused) {
            colors.primary.copy(alpha = 0.65f)
        } else {
            colors.onSurface.copy(alpha = 0.13f)
        },
        label = "searchBorder",
    )

    val selectionColors = remember(colors.primary) {
        TextSelectionColors(
            handleColor = colors.primary,
            backgroundColor = colors.primary.copy(alpha = 0.26f),
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(FIELD_HEIGHT)
            .clip(shape)
            .background(colors.surfaceContainer)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = F3tchSearchIcon,
            contentDescription = null,
            tint = if (focused) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.width(11.dp))

        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                        .semantics { contentDescription = placeholder },
                    textStyle = F3tchTextStyles.SearchInput.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    singleLine = true,
                    maxLines = 1,
                    keyboardOptions = KeyboardOptions(
                        // No autocorrect, no capitalisation: this box is matched
                        // against package names and file paths, and an IME
                        // rewriting "gmai" into "Gmail " breaks prefix matching.
                        autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Search,
                    ),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    interactionSource = interactionSource,
                )
            }
            if (value.text.isEmpty()) {
                Text(
                    text = placeholder,
                    style = F3tchTextStyles.SearchInput,
                    color = colors.onSurfaceVariant.copy(alpha = 0.65f),
                    maxLines = 1,
                )
            }
        }

        if (onClear != null && value.text.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            F3tchIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Clear search",
                onClick = onClear,
            )
        }

        if (trailing != null) {
            Spacer(Modifier.width(4.dp))
            CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                trailing()
            }
        }
    }
}

private val F3tchSearchIcon = Icons.Rounded.Search

/**
 * 52dp. Tall enough to be the obvious target on the screen, short enough that
 * it does not read as an empty panel — which is what 54dp with oversized
 * placeholder type looked like.
 */
private val FIELD_HEIGHT = 52.dp

/**
 * A full pill.
 *
 * Reversed from the earlier 15dp: with tinted icon tiles and 24dp cards
 * around it, a lightly-rounded rectangle was the only timid shape on the
 * screen and read as unfinished. A pill is also the least ambiguous shape for
 * "type here", which is what this control is for.
 */
private val FIELD_RADIUS = 26.dp

val SearchFieldHeight = FIELD_HEIGHT
