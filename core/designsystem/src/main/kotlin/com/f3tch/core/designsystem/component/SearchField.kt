package com.f3tch.core.designsystem.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.glass.GlassElement
import com.f3tch.core.designsystem.icon.F3tchIcons
import com.f3tch.core.designsystem.theme.F3tchTextStyles

/**
 * The unified search field.
 *
 * Built on [BasicTextField] rather than `OutlinedTextField` on purpose.
 * Material's text fields bring a `TextFieldDecorationBox` with animated label
 * transitions, container colour animations and an indicator line — all of which
 * recompose on focus and on every value change, and none of which f3tch wants.
 * On a surface that must stay smooth while a query runs on every keystroke, the
 * right move is to own the decoration.
 *
 * Takes [TextFieldValue] rather than a `String` so the caller controls the
 * cursor: after a suggestion is accepted the caret has to land at the end, and
 * a `String`-based field cannot express that.
 */
@Composable
fun F3tchSearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Clearing has to reset the caller's `TextFieldValue` as well as the
     * query, so it is an explicit callback rather than something this
     * composable fakes by emitting an empty change.
     */
    onClear: (() -> Unit)? = null,
    placeholder: String = "Search apps, files, people…",
    focusRequester: FocusRequester? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()

    val selectionColors = remember(colors.primary) {
        TextSelectionColors(
            handleColor = colors.primary,
            backgroundColor = colors.primary.copy(alpha = 0.26f),
        )
    }

    GlassElement(
        modifier = modifier.fillMaxWidth().height(FIELD_HEIGHT),
        shape = MaterialTheme.shapes.large,
        selected = focused,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Icon(
                imageVector = F3tchIcons.Search,
                contentDescription = null,
                tint = if (focused) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))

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
                            // No autocorrect and no capitalisation: this box is
                            // matched against package names and file paths, and
                            // the IME "helpfully" rewriting "gmai" into "Gmail "
                            // with a trailing space breaks prefix matching.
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
                        color = colors.onSurfaceVariant.copy(alpha = 0.7f),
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
                Spacer(Modifier.width(6.dp))
                CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) {
                    trailing()
                }
            }
        }
    }
}

private val FIELD_HEIGHT = 50.dp

/** Height the field occupies, so callers can size the panel without measuring. */
val SearchFieldHeight = FIELD_HEIGHT

