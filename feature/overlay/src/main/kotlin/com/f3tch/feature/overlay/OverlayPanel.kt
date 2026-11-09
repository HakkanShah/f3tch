package com.f3tch.feature.overlay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import com.f3tch.core.designsystem.LocalHapticsEnabled
import com.f3tch.sources.actions.QuickAction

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
    hapticsEnabled: Boolean,
    focusEpoch: Int,
    iconLoader: AppIconLoader?,
    onQueryChange: (String) -> Unit,
    onResultClick: (SearchResult) -> Unit,
    onResultForget: (SearchResult) -> Unit,
    quickActions: List<String>,
    quickActionCatalogue: List<QuickAction>,
    serviceBound: Boolean,
    onQuickActionsChanged: (List<String>) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    F3tchTheme(forceDark = true) {
        CompositionLocalProvider(
            LocalGlassStyle provides if (blurActive) GlassStyle.Blurred else GlassStyle.Solid,
            LocalHapticsEnabled provides hapticsEnabled,
        ) {
            // Floating, so it is inset on every side including the bottom.
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
            ) {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Elevation shadow only when the fill is opaque.
                        //
                        // Android draws a shadow for the outline and the
                        // content sits on top of it — so with a translucent
                        // fill the shadow shows *through* the panel, as a
                        // dark band hugging the inside of every edge. It
                        // looked like an uneven background, and lowering the
                        // fill from 0.62 to 0.46 alpha for a better glass
                        // made it worse.
                        //
                        // Nothing is lost by dropping it there: separating
                        // the panel from what is behind it is exactly what
                        // the backdrop blur already does, and the hairline
                        // carries the edge. The solid fallback keeps the
                        // shadow, because at 0.97 alpha nothing bleeds
                        // through and the blur is not available to help.
                        .then(
                            if (blurActive) {
                                Modifier
                            } else {
                                Modifier.shadow(
                                    elevation = GlassPanelElevation,
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(
                                        F3tchRadius.Panel,
                                    ),
                                    clip = false,
                                    ambientColor = Color.Black,
                                    spotColor = Color.Black,
                                )
                            },
                        )
                        // Fixed once there is a query, not wrapped.
                        //
                        // This is what stops the panel jumping as you type.
                        // The window is WRAP_CONTENT, results arrive in three
                        // waves (instant, index, remote), and every wave that
                        // added or removed a row resized the window and moved
                        // it — up to three times per keystroke, on a surface
                        // anchored to the bottom of the screen, so the whole
                        // panel visibly hopped under the user's thumb.
                        //
                        // Deliberately not animated between the two heights:
                        // animating would resize the window on every frame of
                        // the animation, which is the same bug with better
                        // manners. One resize on the first keystroke, then
                        // nothing.
                        .then(
                            if (queryText.isEmpty()) {
                                Modifier.heightIn(max = PANEL_MAX_HEIGHT)
                            } else {
                                Modifier.height(PANEL_MAX_HEIGHT)
                            },
                        ),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(F3tchRadius.Panel),
                ) {
                    Column(Modifier.padding(top = 10.dp, bottom = 6.dp)) {
                        SearchSurface(
                            queryText = queryText,
                            results = results,
                            onQueryChange = onQueryChange,
                            onResultClick = onResultClick,
                            onResultForget = onResultForget,
                            quickActionCatalogue = quickActionCatalogue,
                            serviceBound = serviceBound,
                            currentQuickActions = quickActions,
                            onQuickActionsChanged = onQuickActionsChanged,
                            onSubmit = onSubmit,
                            iconLoader = iconLoader,
                            // Bottom padding inside the scroller, so the last
                            // row clears the panel edge instead of being
                            // sliced off by the height cap.
                            listPadding = PaddingValues(
                                start = 4.dp,
                                end = 4.dp,
                                top = 4.dp,
                                bottom = 10.dp,
                            ),
                            grouped = false,
                            focusEpoch = focusEpoch,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Caps the panel at roughly half a phone screen.
 *
 * Down from 520dp, which in practice reached most of the way up the display
 * and left the app underneath barely visible — at which point the overlay may
 * as well have been an activity. This is a jump-to surface: the user should
 * keep sight of where they were.
 */
private val PANEL_MAX_HEIGHT = 440.dp

/** Needed by the window layout code to size the window before measuring. */
val OverlayPanelMaxHeight = PANEL_MAX_HEIGHT

