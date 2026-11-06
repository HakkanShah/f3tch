package com.f3tch.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * f3tch's static palette, used when dynamic colour is unavailable (pre-API 31)
 * or deliberately turned off.
 *
 * ### Rules this palette follows
 *
 * **Neutrals do the work.** The surface ramp is a warm grey — a touch of red
 * and yellow in the channels, no blue cast — so glass over a photo reads as
 * glass rather than as a blue filter. The steps are perceptually even, which
 * is what lets a stack of translucent layers stay legible.
 *
 * **One accent, used sparingly.** A muted amber, for the caret, the focus
 * ring, the selected chip and nothing else. It is deliberately not a saturated
 * blue or violet: those read as generic, and at the alphas glass needs they
 * turn into a wash.
 *
 * **No gradients anywhere.** Depth in f3tch comes from a hairline border, a
 * one-pixel specular highlight on the top edge, and real elevation shadow.
 * A gradient fill is the cheap substitute for all three and looks like it.
 */
internal object F3tchPalette {

    // --- Accent: muted amber -------------------------------------------------
    val Amber80 = Color(0xFFEFC98E)
    val Amber60 = Color(0xFFD9A460)
    val Amber40 = Color(0xFFA2733A)
    val Amber20 = Color(0xFF5B3D17)
    val Amber10 = Color(0xFF32200A)

    // --- Secondary: desaturated slate, for non-accent emphasis --------------
    val Slate80 = Color(0xFFC6C7CC)
    val Slate60 = Color(0xFF8F9199)
    val Slate40 = Color(0xFF5E6067)
    val Slate20 = Color(0xFF32343A)

    // --- Warm neutral ramp ---------------------------------------------------
    val Neutral99 = Color(0xFFFCFAF8)
    val Neutral98 = Color(0xFFF8F6F3)
    val Neutral96 = Color(0xFFF2EFEB)
    val Neutral94 = Color(0xFFEBE8E3)
    val Neutral90 = Color(0xFFE2DED8)
    val Neutral80 = Color(0xFFC6C2BC)
    val Neutral60 = Color(0xFF8E8A85)
    val Neutral40 = Color(0xFF5B5853)
    val Neutral30 = Color(0xFF433F3B)
    val Neutral24 = Color(0xFF35322E)
    val Neutral20 = Color(0xFF2B2825)
    val Neutral16 = Color(0xFF231F1D)
    val Neutral12 = Color(0xFF1A1816)
    val Neutral10 = Color(0xFF161412)
    val Neutral06 = Color(0xFF0E0D0C)

    val Error80 = Color(0xFFF2B8B5)
    val Error40 = Color(0xFFB3261E)
    val Error20 = Color(0xFF601410)
}

/**
 * Dark scheme. This is the one that matters most: the overlay is usually drawn
 * over someone else's app, and dark glass both reads better over arbitrary
 * content and costs less on OLED.
 */
internal val F3tchDarkColors = darkColorScheme(
    primary = F3tchPalette.Amber80,
    onPrimary = F3tchPalette.Amber20,
    primaryContainer = F3tchPalette.Amber40,
    onPrimaryContainer = F3tchPalette.Amber80,
    inversePrimary = F3tchPalette.Amber40,

    secondary = F3tchPalette.Slate80,
    onSecondary = F3tchPalette.Slate20,
    secondaryContainer = F3tchPalette.Slate20,
    onSecondaryContainer = F3tchPalette.Slate80,

    tertiary = F3tchPalette.Amber60,
    onTertiary = F3tchPalette.Amber10,
    tertiaryContainer = F3tchPalette.Amber20,
    onTertiaryContainer = F3tchPalette.Amber80,

    background = F3tchPalette.Neutral06,
    onBackground = F3tchPalette.Neutral90,

    surface = F3tchPalette.Neutral10,
    onSurface = F3tchPalette.Neutral90,
    surfaceVariant = F3tchPalette.Neutral24,
    onSurfaceVariant = F3tchPalette.Neutral80,

    surfaceContainerLowest = F3tchPalette.Neutral06,
    surfaceContainerLow = F3tchPalette.Neutral10,
    surfaceContainer = F3tchPalette.Neutral12,
    surfaceContainerHigh = F3tchPalette.Neutral16,
    surfaceContainerHighest = F3tchPalette.Neutral20,

    inverseSurface = F3tchPalette.Neutral90,
    inverseOnSurface = F3tchPalette.Neutral16,

    outline = F3tchPalette.Neutral60,
    outlineVariant = F3tchPalette.Neutral30,

    error = F3tchPalette.Error80,
    onError = F3tchPalette.Error20,
    errorContainer = F3tchPalette.Error20,
    onErrorContainer = F3tchPalette.Error80,

    scrim = Color.Black,
)

internal val F3tchLightColors = lightColorScheme(
    primary = F3tchPalette.Amber40,
    onPrimary = Color.White,
    primaryContainer = F3tchPalette.Amber80,
    onPrimaryContainer = F3tchPalette.Amber10,
    inversePrimary = F3tchPalette.Amber80,

    secondary = F3tchPalette.Slate40,
    onSecondary = Color.White,
    secondaryContainer = F3tchPalette.Slate80,
    onSecondaryContainer = F3tchPalette.Slate20,

    tertiary = F3tchPalette.Amber40,
    onTertiary = Color.White,
    tertiaryContainer = F3tchPalette.Amber80,
    onTertiaryContainer = F3tchPalette.Amber10,

    background = F3tchPalette.Neutral99,
    onBackground = F3tchPalette.Neutral10,

    surface = F3tchPalette.Neutral98,
    onSurface = F3tchPalette.Neutral10,
    surfaceVariant = F3tchPalette.Neutral94,
    onSurfaceVariant = F3tchPalette.Neutral40,

    surfaceContainerLowest = Color.White,
    surfaceContainerLow = F3tchPalette.Neutral99,
    surfaceContainer = F3tchPalette.Neutral96,
    surfaceContainerHigh = F3tchPalette.Neutral94,
    surfaceContainerHighest = F3tchPalette.Neutral90,

    inverseSurface = F3tchPalette.Neutral16,
    inverseOnSurface = F3tchPalette.Neutral96,

    outline = F3tchPalette.Neutral60,
    outlineVariant = F3tchPalette.Neutral80,

    error = F3tchPalette.Error40,
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = F3tchPalette.Error20,

    scrim = Color.Black,
)
