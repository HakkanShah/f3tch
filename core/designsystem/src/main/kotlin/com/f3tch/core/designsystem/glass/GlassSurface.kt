package com.f3tch.core.designsystem.glass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * How translucent f3tch's surfaces should be, given what the window can do.
 *
 * Provided down the tree so a composable never has to know whether the window
 * behind it is blurred. When blur is live the panel can afford to be genuinely
 * see-through; when it is not, the same composable has to be nearly opaque to
 * stay readable, and that decision belongs in exactly one place.
 */
@Immutable
data class GlassStyle(
    /** Opacity of the panel fill. */
    val panelAlpha: Float,
    /** Opacity of a row/chip sitting on top of the panel. */
    val elementAlpha: Float,
    /** Whether the window behind is really being blurred. */
    val blurred: Boolean,
) {
    companion object {
        /** Window blur is live: lean on it and stay properly translucent. */
/**
         * Markedly more transparent than it was (0.62), because the backdrop
         * blur behind it is now strong enough to carry legibility on its own.
         * At 0.62 over a blurred backdrop the panel was doing the blur's job
         * twice and the effect read as flat grey: the wallpaper's colour and
         * luminance, which is the whole point of glass, never came through.
         */
        val Blurred = GlassStyle(panelAlpha = 0.46f, elementAlpha = 0.12f, blurred = true)

        /**
         * No window blur. Translucency now costs legibility instead of buying
         * depth, so the panel becomes near-solid and depth comes from the
         * border, the specular edge and the shadow alone.
         */
        val Solid = GlassStyle(panelAlpha = 0.97f, elementAlpha = 0.07f, blurred = false)
    }
}

val LocalGlassStyle = compositionLocalOf { GlassStyle.Solid }

/**
 * The glass look, drawn in one pass.
 *
 * Three layers, in this order:
 *
 *  1. **Fill** — the theme surface at [GlassStyle.panelAlpha]. Flat colour, not
 *     a gradient. A gradient fill is what makes translucent UI look synthetic;
 *     real glass is uniform and gets its variation from what is behind it.
 *  2. **Specular edge** — a one-pixel highlight on the *top* arc only, fading
 *     out by the horizontal midpoint. This is a border effect, not a fill: it
 *     mimics a lit bevel catching light from above, which is what sells
 *     thickness. It is the only place in f3tch that uses a gradient, and it is
 *     confined to a 1px stroke.
 *  3. **Hairline** — a full-perimeter border at low alpha, so the panel has a
 *     defined edge against both dark and light content behind it.
 *
 * Everything is drawn in a single `drawWithCache` block: the brushes and
 * stroke are built once per size change rather than per frame, and there are
 * no extra layers to composite. That matters because this surface is on screen
 * during every keystroke.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    style: GlassStyle = LocalGlassStyle.current,
    tint: Color = MaterialTheme.colorScheme.surface,
    // Both raised now that the shadow no longer draws under this surface.
    // The edge was being carried by a shadow bleeding through the fill; with
    // that gone the hairline and the lit top edge have to do it alone, and
    // against a strongly blurred backdrop a faint line simply disappears.
    borderAlpha: Float = 0.22f,
    highlightAlpha: Float = 0.30f,
    content: @Composable BoxScope.() -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    // On light surfaces a white highlight is invisible; the lit edge has to be
    // a darker line instead, or the panel loses its top edge entirely.
    val highlightColor = if (isDark) Color.White else Color.Black
    val borderColor = MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                val hairlinePx = 1f.coerceAtLeast(density * 0.75f)
                val fill = tint.copy(alpha = style.panelAlpha)

                val specular = Brush.horizontalGradient(
                    0.0f to highlightColor.copy(alpha = 0f),
                    0.22f to highlightColor.copy(alpha = highlightAlpha),
                    0.55f to highlightColor.copy(alpha = highlightAlpha * 0.35f),
                    1.0f to highlightColor.copy(alpha = 0f),
                )
                val hairline = borderColor.copy(alpha = borderAlpha)

                onDrawBehind {
                    drawOutline(outline, fill)
                    drawOutline(outline, hairline, Stroke(width = hairlinePx))
                    // Clip the specular stroke to the top ~40% so only the
                    // upper arc is lit.
                    clipRect(bottom = size.height * 0.4f) {
                        drawOutline(outline, specular, Stroke(width = hairlinePx * 1.5f))
                    }
                }
            },
        content = content,
    )
}

/**
 * A row/chip surface for use *inside* a [GlassSurface].
 *
 * Just a tinted fill and an optional hairline — no second specular edge.
 * Stacking lit edges is what turns a translucent UI into mush; only the
 * outermost surface gets one.
 */
@Composable
fun GlassElement(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    style: GlassStyle = LocalGlassStyle.current,
    selected: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier.drawWithCache {
            val outline = shape.createOutline(size, layoutDirection, this)
            // A selected chip is marked by its border and its label, not by
            // a tinted fill. At 0.16 the amber wash over a dark surface came
            // out muddy brown; the border carries the state cleanly.
            val fill = if (selected) {
                accent.copy(alpha = 0.07f)
            } else {
                onSurface.copy(alpha = style.elementAlpha)
            }
            val border = if (selected) accent.copy(alpha = 0.55f) else Color.Transparent
            val strokePx = 1f.coerceAtLeast(density * 0.75f)
            onDrawBehind {
                drawOutline(outline, fill)
                if (border != Color.Transparent) {
                    drawOutline(outline, border, Stroke(width = strokePx))
                }
            }
        },
        content = content,
    )
}

// --- small helpers ----------------------------------------------------------

private fun Color.luminance(): Float =
    0.2126f * red + 0.7152f * green + 0.0722f * blue

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOutline(
    outline: androidx.compose.ui.graphics.Outline,
    color: Color,
    style: androidx.compose.ui.graphics.drawscope.DrawStyle =
        androidx.compose.ui.graphics.drawscope.Fill,
) {
    when (outline) {
        is androidx.compose.ui.graphics.Outline.Rectangle ->
            drawRect(
                color,
                topLeft = Offset(outline.rect.left, outline.rect.top),
                size = Size(outline.rect.width, outline.rect.height),
                style = style,
            )
        is androidx.compose.ui.graphics.Outline.Rounded ->
            drawPath(androidx.compose.ui.graphics.Path().apply { addRoundRect(outline.roundRect) }, color, style = style)
        is androidx.compose.ui.graphics.Outline.Generic ->
            drawPath(outline.path, color, style = style)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawOutline(
    outline: androidx.compose.ui.graphics.Outline,
    brush: Brush,
    style: androidx.compose.ui.graphics.drawscope.DrawStyle,
) {
    when (outline) {
        is androidx.compose.ui.graphics.Outline.Rectangle ->
            drawRect(
                brush,
                topLeft = Offset(outline.rect.left, outline.rect.top),
                size = Size(outline.rect.width, outline.rect.height),
                style = style,
            )
        is androidx.compose.ui.graphics.Outline.Rounded ->
            drawPath(androidx.compose.ui.graphics.Path().apply { addRoundRect(outline.roundRect) }, brush, style = style)
        is androidx.compose.ui.graphics.Outline.Generic ->
            drawPath(outline.path, brush, style = style)
    }
}

/** Elevation used for the panel's real shadow. */
val GlassPanelElevation: Dp = 18.dp
