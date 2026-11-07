package com.f3tch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.f3tch.core.designsystem.theme.F3tchTheme
import com.f3tch.core.designsystem.theme.F3tchTints
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Candidate app marks and floating-bubble shapes, drawn as real vector paths so
 * whichever wins can be lifted straight into a VectorDrawable.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = F3tchApplication::class, qualifiers = "w411dp-h891dp-xhdpi")
class MarkExplorationTest {

    @get:Rule val compose = createComposeRule()

    private val ink = Color(0xFF0B0B0C)
    private val amber = F3tchTints.Amber

    // --- 1. Aperture: three blades around a void. Reads as "focus", not "search". ---
    private fun DrawScope.aperture(c: Color) {
        val s = size.minDimension
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = s * 0.36f
        val w = s * 0.115f
        repeat(3) { i ->
            val a = Math.toRadians((i * 120.0) - 90.0)
            drawArc(
                color = c,
                startAngle = (i * 120f) - 60f,
                sweepAngle = 96f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r),
                size = Size(r * 2, r * 2),
                style = Stroke(width = w, cap = StrokeCap.Round),
            )
            // short blade tail into the centre
            drawLine(
                color = c,
                start = Offset(cx + (r * Math.cos(a)).toFloat(), cy + (r * Math.sin(a)).toFloat()),
                end = Offset(cx + (r * 0.30f * Math.cos(a)).toFloat(), cy + (r * 0.30f * Math.sin(a)).toFloat()),
                strokeWidth = w,
                cap = StrokeCap.Round,
            )
        }
    }

    // --- 2. Echo: three ripples opening right off a dot. "fetch" as a signal. ---
    private fun DrawScope.echo(c: Color) {
        val s = size.minDimension
        val cx = size.width * 0.30f
        val cy = size.height / 2f
        val w = s * 0.105f
        drawCircle(c, radius = s * 0.075f, center = Offset(cx, cy))
        listOf(0.19f, 0.31f, 0.43f).forEachIndexed { i, f ->
            val r = s * f
            drawArc(
                color = c.copy(alpha = 1f - i * 0.22f),
                startAngle = -52f, sweepAngle = 104f, useCenter = false,
                topLeft = Offset(cx - r, cy - r), size = Size(r * 2, r * 2),
                style = Stroke(width = w, cap = StrokeCap.Round),
            )
        }
    }

    // --- 3. Notch-f: solid squircle, lowercase f knocked out, crossbar runs to the edge. ---
    private fun DrawScope.notchF(c: Color) {
        val s = size.minDimension
        val pad = s * 0.08f
        val box = Rect(pad, pad, size.width - pad, size.height - pad)
        val r = s * 0.27f
        val body = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(box, androidx.compose.ui.geometry.CornerRadius(r, r))) }
        val stem = s * 0.115f
        val cut = Path().apply {
            // vertical stem of the f
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    Rect(size.width * 0.44f, size.height * 0.26f, size.width * 0.44f + stem, size.height * 0.80f),
                    androidx.compose.ui.geometry.CornerRadius(stem / 2, stem / 2),
                )
            )
            // hook
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    Rect(size.width * 0.44f, size.height * 0.20f, size.width * 0.70f, size.height * 0.20f + stem),
                    androidx.compose.ui.geometry.CornerRadius(stem / 2, stem / 2),
                )
            )
            // crossbar, running past the stem on both sides
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    Rect(size.width * 0.24f, size.height * 0.46f, size.width * 0.78f, size.height * 0.46f + stem),
                    androidx.compose.ui.geometry.CornerRadius(stem / 2, stem / 2),
                )
            )
        }
        drawPath(Path().apply { op(body, cut, PathOperation.Difference) }, c)
    }

    // --- 4. Bracket: [ · ] — the command-palette mark. ---
    private fun DrawScope.bracket(c: Color) {
        val s = size.minDimension
        val w = s * 0.11f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val h = s * 0.34f
        val x = s * 0.27f
        val arm = s * 0.14f
        listOf(-1f, 1f).forEach { side ->
            val px = cx + side * x
            drawLine(c, Offset(px, cy - h), Offset(px, cy + h), w, StrokeCap.Round)
            drawLine(c, Offset(px, cy - h), Offset(px - side * arm, cy - h), w, StrokeCap.Round)
            drawLine(c, Offset(px, cy + h), Offset(px - side * arm, cy + h), w, StrokeCap.Round)
        }
        drawCircle(c, radius = s * 0.085f, center = Offset(cx, cy))
    }

    // --- 5. Funnel (the current mark, for honest comparison). ---
    private fun DrawScope.funnel(c: Color) {
        val s = size.minDimension
        val w = s * 0.115f
        val cx = size.width / 2f
        val top = size.height * 0.26f
        listOf(0.40f, 0.26f, 0.13f).forEachIndexed { i, half ->
            val y = top + i * s * 0.17f
            drawLine(c, Offset(cx - s * half, y), Offset(cx + s * half, y), w, StrokeCap.Round)
        }
        drawCircle(c, radius = s * 0.075f, center = Offset(cx, top + s * 0.53f))
    }

    // --- 6. Lens-3: the 3's lower bowl closes into a ring. The glyph IS the lens. ---
    private fun DrawScope.lens3(c: Color) {
        val s = size.minDimension
        val w = s * 0.115f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = s * 0.235f
        // lower bowl as a near-full ring
        drawArc(
            color = c, startAngle = -118f, sweepAngle = 300f, useCenter = false,
            topLeft = Offset(cx - r, cy - r + s * 0.12f), size = Size(r * 2, r * 2),
            style = Stroke(width = w, cap = StrokeCap.Round),
        )
        // upper bowl of the 3
        val ur = s * 0.165f
        drawArc(
            color = c, startAngle = -170f, sweepAngle = 236f, useCenter = false,
            topLeft = Offset(cx - ur, cy - ur - s * 0.18f), size = Size(ur * 2, ur * 2),
            style = Stroke(width = w, cap = StrokeCap.Round),
        )
    }

    private val marks: List<Pair<String, DrawScope.(Color) -> Unit>> = listOf(
        "aperture" to { c -> aperture(c) },
        "echo" to { c -> echo(c) },
        "notch f" to { c -> notchF(c) },
        "bracket" to { c -> bracket(c) },
        "funnel (now)" to { c -> funnel(c) },
        "lens 3" to { c -> lens3(c) },
    )

    @Composable
    private fun MarkCell(label: String, draw: DrawScope.(Color) -> Unit) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // on amber tile, as a launcher icon
            Box(
                Modifier.size(80.dp).clip(RoundedCornerShape(22.dp)).background(amber),
                contentAlignment = Alignment.Center,
            ) { Canvas(Modifier.size(80.dp)) { draw(ink) } }
            Spacer(Modifier.height(8.dp))
            // small, monochrome — the real legibility test
            Box(
                Modifier.size(28.dp),
                contentAlignment = Alignment.Center,
            ) { Canvas(Modifier.size(28.dp)) { draw(Color.White) } }
            Spacer(Modifier.height(6.dp))
            Text(label, fontSize = 11.sp, color = Color.White.copy(alpha = 0.55f))
        }
    }

    @Test
    fun `logo concepts`() {
        compose.setContent {
            F3tchTheme(darkTheme = true) {
                Column(
                    Modifier.fillMaxSize().background(Color(0xFF151517)).padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("f3tch — mark concepts", fontSize = 15.sp, color = Color.White)
                    Text(
                        "launcher tile, then 28dp monochrome (status bar / notification)",
                        fontSize = 11.sp, color = Color.White.copy(alpha = 0.45f),
                    )
                    Spacer(Modifier.height(26.dp))
                    marks.chunked(3).forEach { row ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) { row.forEach { (l, d) -> MarkCell(l, d) } }
                        Spacer(Modifier.height(30.dp))
                    }
                }
            }
        }
        capture("marks.png")
    }

    // ------------------------------------------------------------------
    // Floating bubble: the user wants it SMALLER. Current is a 56dp circle.
    // ------------------------------------------------------------------
    @Composable
    private fun BubbleRow(label: String, note: String, content: @Composable () -> Unit) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(96.dp), contentAlignment = Alignment.Center) { content() }
            Spacer(Modifier.width(18.dp))
            Column {
                Text(label, fontSize = 13.5.sp, color = Color.White)
                Text(note, fontSize = 11.5.sp, color = Color.White.copy(alpha = 0.45f))
            }
        }
    }

    @Test
    fun `bubble concepts`() {
        compose.setContent {
            F3tchTheme(darkTheme = true) {
                Column(
                    Modifier.fillMaxSize().background(Color(0xFF241F1B)).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("floating bubble — size study", fontSize = 15.sp, color = Color.White)
                    Spacer(Modifier.height(10.dp))

                    BubbleRow("Circle 56dp", "what ships today — a generic system button") {
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).background(Color(0xFF1A1A1D))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Canvas(Modifier.size(56.dp)) { aperture(amber) } }
                    }
                    BubbleRow("Circle 40dp", "same shape, 29% less area") {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF1A1A1D))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Canvas(Modifier.size(40.dp)) { aperture(amber) } }
                    }
                    BubbleRow("Edge tab 14x44dp", "tucked half off-screen; swipe in to open") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            Box(
                                Modifier.width(14.dp).height(44.dp)
                                    .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                                    .background(Color(0xFF1A1A1D)),
                                contentAlignment = Alignment.Center,
                            ) { Box(Modifier.width(3.dp).height(18.dp).clip(CircleShape).background(amber)) }
                        }
                    }
                    BubbleRow("Pill 34dp, grows on drag", "idle dot; expands to a hint when touched") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF1A1A1D))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Canvas(Modifier.size(34.dp)) { aperture(amber) } }
                        }
                    }
                    BubbleRow("Quarter-disc, corner", "anchored bottom-right, 36dp radius, no border") {
                        Box(
                            Modifier.size(36.dp)
                                .clip(RoundedCornerShape(topStart = 36.dp))
                                .background(Color(0xFF1A1A1D)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.padding(start = 8.dp, top = 8.dp)) {
                                Canvas(Modifier.size(20.dp)) { aperture(amber) }
                            }
                        }
                    }
                }
            }
        }
        capture("bubbles.png")
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/design-renders").apply { mkdirs() }
        File(dir, name).outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
