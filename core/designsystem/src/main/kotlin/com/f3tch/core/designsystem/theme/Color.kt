package com.f3tch.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * f3tch's palette.
 *
 * ### Why this is the default rather than dynamic colour
 *
 * The first build defaulted to Material You. On a device with a blue-ish
 * wallpaper every surface, switch and accent came out saturated blue, and the
 * app read as a generic social-network clone — the opposite of the intent.
 * Dynamic colour is a good idea for a system surface and a bad idea for a
 * product that needs an identity, because it hands the entire visual
 * character to whatever photo the user set last week. It is still available
 * as an opt-in; it is no longer what you get.
 *
 * ### The palette
 *
 * **Monochrome, plus one warm accent.** Near-black neutrals with a very
 * slight warm cast — not the blue-grey that most dark themes drift into — and
 * a single amber used only for focus, selection and the caret. Nothing else
 * is coloured. This is the most reliable way to look considered rather than
 * decorated, and it is maximally distant from both the blue of social apps
 * and the violet gradient that marks generated UI.
 *
 * **The ramp is perceptually even.** Each surface step is a visible but small
 * increase in lightness, so stacked translucent panels stay legible instead
 * of collapsing into one another.
 */
internal object F3tchPalette {

    // --- Accent: warm amber. Used sparingly, never as a fill. --------------
    val Amber90 = Color(0xFFF7DCB0)
    val Amber70 = Color(0xFFE9A23B)
    val Amber50 = Color(0xFFBE7D1E)
    val Amber30 = Color(0xFF6E4710)
    val Amber20 = Color(0xFF4A2F08)
    val Amber10 = Color(0xFF2A1A04)

    // --- Dark neutrals: warm-leaning near-black ---------------------------
    // True black page on OLED, with cards lifted just enough to read as
    // surfaces. The separation is carried by a hairline border rather than by
    // a large lightness step — a big step looks like grey boxes on black,
    // a hairline looks like a card.
    val Ink00 = Color(0xFF000000)
    val Ink05 = Color(0xFF0A0A0B)
    val Ink10 = Color(0xFF101012)
    val Ink15 = Color(0xFF151518)
    val Ink20 = Color(0xFF1C1C20)
    val Ink25 = Color(0xFF232328)
    val Ink30 = Color(0xFF2B2B31)
    val Ink40 = Color(0xFF3C3C42)
    val Ink60 = Color(0xFF6E6E77)
    val Ink70 = Color(0xFF8C8C96)
    val Ink80 = Color(0xFFA8A8B2)
    val Ink90 = Color(0xFFD6D6DC)
    val Ink95 = Color(0xFFECECEF)
    val Ink99 = Color(0xFFF7F7F8)

    // --- Light neutrals: warm paper, not clinical white -------------------
    val Paper00 = Color(0xFFFFFFFF)
    val Paper05 = Color(0xFFFBFBFA)
    val Paper10 = Color(0xFFF4F4F2)
    val Paper20 = Color(0xFFEAEAE7)
    val Paper30 = Color(0xFFDCDCD8)

    /**
     * Category tints.
     *
     * Four hues, not one accent and not a rainbow. A single-accent palette
     * read as austere to the point of looking unfinished; per-category
     * colour is what every settings UI worth copying actually does, and it
     * gives the eye something to navigate by in a long list.
     *
     * They are chosen as a set: all desaturated, all warm-leaning, all at a
     * similar lightness so no single row shouts. Deliberately earthy — a
     * saturated blue would read as a social app and a violet as generated.
     */
    val TintAmber = Color(0xFFE9A23B)
    val TintClay = Color(0xFFD97757)
    val TintSage = Color(0xFF86A97B)
    val TintTeal = Color(0xFF4FA096)

    val Red70 = Color(0xFFE88B84)
    val Red40 = Color(0xFFB3332A)
    val Red20 = Color(0xFF5C1611)
}

/**
 * Dark scheme — the one that matters most.
 *
 * The overlay is drawn over other apps, where dark glass reads predictably
 * against arbitrary content and costs less on OLED.
 */
internal val F3tchDarkColors = darkColorScheme(
    primary = F3tchPalette.Amber70,
    onPrimary = F3tchPalette.Amber10,
    primaryContainer = F3tchPalette.Amber30,
    onPrimaryContainer = F3tchPalette.Amber90,
    inversePrimary = F3tchPalette.Amber50,

    // Secondary is deliberately neutral. A second hue is how a palette starts
    // looking arbitrary.
    secondary = F3tchPalette.Ink80,
    onSecondary = F3tchPalette.Ink15,
    secondaryContainer = F3tchPalette.Ink25,
    onSecondaryContainer = F3tchPalette.Ink90,

    tertiary = F3tchPalette.Amber90,
    onTertiary = F3tchPalette.Amber20,
    tertiaryContainer = F3tchPalette.Amber20,
    onTertiaryContainer = F3tchPalette.Amber90,

    background = F3tchPalette.Ink00,
    onBackground = F3tchPalette.Ink95,

    surface = F3tchPalette.Ink05,
    onSurface = F3tchPalette.Ink95,
    surfaceVariant = F3tchPalette.Ink20,
    onSurfaceVariant = F3tchPalette.Ink70,

    // Cards sit on Ink15, not Ink10. At Ink10 the step from the Ink00 page
    // was about four percent lightness — technically a ramp, visually one
    // flat black rectangle with text floating on it. Depth has to be
    // perceptible, not merely present.
    surfaceContainerLowest = F3tchPalette.Ink00,
    surfaceContainerLow = F3tchPalette.Ink10,
    surfaceContainer = F3tchPalette.Ink15,
    surfaceContainerHigh = F3tchPalette.Ink20,
    surfaceContainerHighest = F3tchPalette.Ink25,

    inverseSurface = F3tchPalette.Ink95,
    inverseOnSurface = F3tchPalette.Ink10,

    outline = F3tchPalette.Ink40,
    // Dividers sit on top of a card, so they have to clear the card, not the
    // page. Ink25 against Ink15 was invisible.
    outlineVariant = F3tchPalette.Ink30,

    error = F3tchPalette.Red70,
    onError = F3tchPalette.Red20,
    errorContainer = F3tchPalette.Red20,
    onErrorContainer = F3tchPalette.Red70,

    scrim = Color.Black,
)

internal val F3tchLightColors = lightColorScheme(
    primary = F3tchPalette.Amber50,
    onPrimary = Color.White,
    primaryContainer = F3tchPalette.Amber90,
    onPrimaryContainer = F3tchPalette.Amber10,
    inversePrimary = F3tchPalette.Amber70,

    secondary = F3tchPalette.Ink60,
    onSecondary = Color.White,
    secondaryContainer = F3tchPalette.Paper20,
    onSecondaryContainer = F3tchPalette.Ink15,

    tertiary = F3tchPalette.Amber50,
    onTertiary = Color.White,
    tertiaryContainer = F3tchPalette.Amber90,
    onTertiaryContainer = F3tchPalette.Amber10,

    background = F3tchPalette.Paper05,
    onBackground = F3tchPalette.Ink10,

    surface = F3tchPalette.Paper00,
    onSurface = F3tchPalette.Ink10,
    surfaceVariant = F3tchPalette.Paper10,
    onSurfaceVariant = F3tchPalette.Ink60,

    surfaceContainerLowest = Color.White,
    surfaceContainerLow = F3tchPalette.Paper05,
    surfaceContainer = F3tchPalette.Paper10,
    surfaceContainerHigh = F3tchPalette.Paper20,
    surfaceContainerHighest = F3tchPalette.Paper30,

    inverseSurface = F3tchPalette.Ink15,
    inverseOnSurface = F3tchPalette.Paper10,

    outline = F3tchPalette.Ink60,
    outlineVariant = F3tchPalette.Paper30,

    error = F3tchPalette.Red40,
    onError = Color.White,
    errorContainer = Color(0xFFFADBD8),
    onErrorContainer = F3tchPalette.Red20,

    scrim = Color.Black,
)

/**
 * The category palette, public so icon tiles can reference it.
 *
 * Four hues used as a set. See [F3tchPalette] for why these and not a single
 * accent or a full spectrum.
 */
object F3tchTints {
    val Amber = F3tchPalette.TintAmber
    val Clay = F3tchPalette.TintClay
    val Sage = F3tchPalette.TintSage
    val Teal = F3tchPalette.TintTeal
}
