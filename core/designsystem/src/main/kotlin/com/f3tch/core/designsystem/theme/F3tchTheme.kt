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
 * Dynamic colour is on by default on API 31+. For a launcher surface that is
 * the right call on substance, not fashion: the overlay appears on top of the
 * user's own wallpaper and apps, and a palette derived from that wallpaper
 * belongs there in a way that any colour f3tch invents does not. The static
 * palette in [F3tchPalette] is the fallback, not the intent.
 *
 * @param forceDark used by the overlay, which is always dark regardless of the
 *   system setting — it is drawn over arbitrary third-party content, and a
 *   light panel over a dark app (or vice versa) is harder to read than a
 *   consistently dark one.
 */
@Composable
fun F3tchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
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
