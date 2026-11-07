package com.f3tch.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp

/**
 * Type scale.
 *
 * Deliberately uses the platform font rather than bundling one. Roboto (or
 * whatever the OEM substitutes) is already resident in memory and already has
 * the glyph coverage for the user's languages; shipping a font would add ~400KB
 * to the APK and a first-frame hitch to load it, to make the search box look
 * marginally more "designed". Not worth it for a surface measured in
 * milliseconds.
 *
 * The adjustments that are made: slightly tighter tracking on the large sizes
 * (Material's defaults are loose for a dense list), and a nudge up in weight
 * for result titles so they separate from subtitles without a size jump.
 */
internal val F3tchTypography = Typography().let { base ->
    base.copy(
        displaySmall = base.displaySmall.tighten(-0.4f),
        headlineLarge = base.headlineLarge.tighten(-0.3f),
        headlineMedium = base.headlineMedium.tighten(-0.3f),
        headlineSmall = base.headlineSmall.tighten(-0.2f),
        titleLarge = base.titleLarge.copy(
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.2f).sp,
        ),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
        bodyLarge = base.bodyLarge.copy(letterSpacing = 0.sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium),
    )
}

private fun TextStyle.tighten(sp: Float): TextStyle = copy(letterSpacing = sp.sp)

/** Styles specific to f3tch surfaces, outside the Material scale. */
object F3tchTextStyles {

    /**
     * The search field. 19sp: large enough to be comfortable one-handed,
     * small enough that a long query does not wrap in the overlay.
     */
    val SearchInput = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1f).sp,
    )

    /** Result title. */
    val ResultTitle = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 14.5.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1f).sp,
    )

    /** The wordmark. Large and confident — it anchors the whole screen. */
    val Wordmark = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.8f).sp,
    )

    /** Settings row title. */
    val SettingTitle = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 15.5.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1f).sp,
    )

    /** Result subtitle / snippet. */
    val ResultMeta = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 16.5.sp,
        letterSpacing = 0.sp,
    )

    /** Chip label. Slightly heavier than metadata: a chip is a control. */
    val ChipLabel = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
    )

    /**
     * Section headers.
     *
     * Sentence case at a readable size, not tiny letterspaced caps. Expressive
     * leans on type *contrast* for hierarchy; a 11sp tracked-out label is the
     * opposite move and made the sections read as fine print.
     */
    /**
     * Small, heavy and widely letterspaced, because the label is now the only
     * place a category is named — it moved out of every result row. Left in
     * sentence case on purpose: an uppercase transform mangles proper nouns,
     * means nothing in scripts with no case, and is read as an initialism by
     * TalkBack. The letterspacing supplies the same crispness honestly.
     */
    val SectionLabel = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.1.sp,
    )

    /** Under a 44dp tile, so it must stay narrow enough not to force a reflow. */
    val TileLabel = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.sp,
    )

    val Monogram = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp,
        textAlign = TextAlign.Center,
    )
}
