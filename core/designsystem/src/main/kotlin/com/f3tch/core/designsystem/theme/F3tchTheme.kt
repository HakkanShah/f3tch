package com.f3tch.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * f3tch's theme.
 *
 * Dynamic colour is **off** by default, which is a reversal. The argument for
 * it — that a surface drawn over the user's wallpaper should borrow from it —
 * is real but loses to the practical outcome: on a device with a blue-ish
 * wallpaper every switch, chip and accent came out saturated blue and the app
 * looked like a generic social client. Handing an app's entire visual
 * identity to whatever photo the user set last week is not a design decision,
 * it is the absence of one. [F3tchPalette] is now the intent; dynamic colour
 * is available for anyone who prefers it.
 *
 * @param forceDark used by the overlay, which is always dark regardless of the
 *   system setting — it is drawn over arbitrary third-party content, and a
 *   light panel over a dark app (or vice versa) is harder to read than a
 *   consistently dark one.
 */
@Composable
fun F3tchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    forceDark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val useDark = darkTheme || forceDark

    val colorScheme: ColorScheme = remember(useDark, dynamicColor) {
        val supportsDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        when {
            supportsDynamic && useDark -> dynamicDarkColorScheme(context)
            supportsDynamic -> dynamicLightColorScheme(context)
            useDark -> F3tchDarkColors
            else -> F3tchLightColors
        }
    }

    CompositionLocalProvider(
        // Material's default ripple is tuned for opaque surfaces; at glass
        // alphas it washes the whole row out. Dialled down so a press reads as
        // a press rather than a flash.
        LocalRippleConfiguration provides RippleConfiguration(
            color = colorScheme.onSurface,
        ),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = F3tchTypography,
            shapes = F3tchShapes,
            content = content,
        )
    }
}
