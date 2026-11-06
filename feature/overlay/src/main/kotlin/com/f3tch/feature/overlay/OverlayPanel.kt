package com.f3tch.feature.overlay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.glass.GlassPanelElevation
import com.f3tch.core.designsystem.glass.GlassStyle
import com.f3tch.core.designsystem.glass.GlassSurface
import com.f3tch.core.designsystem.glass.LocalGlassStyle
import com.f3tch.core.designsystem.icon.AppIconLoader
import com.f3tch.core.designsystem.theme.F3tchRadius
import com.f3tch.core.designsystem.theme.F3tchTheme
import com.f3tch.core.model.SearchResult
import com.f3tch.core.search.SearchResults
import com.f3tch.feature.search.SearchSurface

/**
 * The glass panel the overlay shows.
 *
 * ### Always dark
 *
 * [F3tchTheme] is forced dark here regardless of the system setting. The panel
 * is drawn on top of someone else's app, and a light panel over a dark video
 * (or the reverse) is harder to read than a consistently dark one; dark glass
 * also behaves predictably over arbitrary content because it darkens rather
 * than washing out.
 *
 * ### Where the blur comes from
 *
 * Not from here. The actual backdrop blur is a window-level flag applied by
 * [com.f3tch.feature.overlay.internal.OverlayWindows]; the composable only
 * needs to know *whether* it got one, which arrives as [blurActive] and
 * selects between the translucent and near-solid glass styles. A
 * `Modifier.blur` would blur the panel's own content, which is the opposite of
 * what is wanted.
 */
@Composable
fun OverlayPanel(
    queryText: String,
    results: SearchResults,
    blurActive: Boolean,
    iconLoader: AppIconLoader?,
    onQueryChange: (String) -> Unit,
    onResultClick: (SearchResult) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    F3tchTheme(forceDark = true) {
        CompositionLocalProvider(
            LocalGlassStyle provides if (blurActive) GlassStyle.Blurred else GlassStyle.Solid,
        ) {
            Box(modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        // A real elevation shadow, drawn by the platform. This
                        // and the hairline are what give the panel depth; there
                        // is no gradient anywhere in it.
                        .shadow(
                            elevation = GlassPanelElevation,
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(F3tchRadius.Panel),
                            clip = false,
                            ambientColor = Color.Black,
                            spotColor = Color.Black,
                        )
                        .heightIn(max = PANEL_MAX_HEIGHT),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(F3tchRadius.Panel),
                ) {
                    Column(Modifier.padding(vertical = 10.dp)) {
                        SearchSurface(
                            queryText = queryText,
                            results = results,
                            onQueryChange = onQueryChange,
                            onResultClick = onResultClick,
                            onSubmit = onSubmit,
                            iconLoader = iconLoader,
                            listPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Caps the panel at roughly two thirds of a phone screen.
 *
 * The overlay is a jump-to surface, not a browsing one: it should leave the
 * app underneath visible so the user keeps their context, and a panel that
 * fills the screen may as well have been an activity.
 */
private val PANEL_MAX_HEIGHT = 520.dp

/** Needed by the window layout code to size the window before measuring. */
val OverlayPanelMaxHeight = PANEL_MAX_HEIGHT

