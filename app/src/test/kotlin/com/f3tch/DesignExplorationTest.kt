package com.f3tch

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
 * Renders several candidate designs side by side so a direction can be chosen
 * from pictures rather than from description.
 *
 * This is exploration, not production: nothing here is wired into the app.
 * Once a direction is picked, it gets built properly in the design system and
 * this file's losing options are deleted.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = F3tchApplication::class, qualifiers = "w411dp-h891dp-xhdpi")
class DesignExplorationTest {

    @get:Rule val compose = createComposeRule()

    private data class Row3(
        val title: String,
        val meta: String,
        val icon: ImageVector,
        val tint: Color,
        val category: String,
    )

    private val rows = listOf(
        Row3("Invoice Ninja", "App", Icons.Rounded.Apps, F3tchTints.Amber, "Apps"),
        Row3("Invoice-2026-04.pdf", "Documents/Accounts", Icons.Rounded.Description, F3tchTints.Clay, "Files"),
        Row3("invoice-template.xlsx", "Downloads", Icons.Rounded.Description, F3tchTints.Clay, "Files"),
        Row3("Priya Raman", "+44 7700 900412", Icons.Rounded.Person, F3tchTints.Sage, "People"),
    )

    // ---------------------------------------------------------------------
    // Direction A — Command palette. Dense, type-led, keyboard-shaped.
    // Reference points: Spotlight, Raycast. Rows are compact, the category
    // sits on the right as a quiet label, nothing is boxed.
    // ---------------------------------------------------------------------
    @Composable
    private fun DirectionA() {
        val c = MaterialTheme.colorScheme
        Column(
            Modifier
                .fillMaxWidth()
                .padding(10.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF0D0D0F))
                .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(20.dp)),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = c.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("inv", fontSize = 17.sp, color = c.onSurface, fontWeight = FontWeight.Normal)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
            rows.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(r.icon, null, tint = r.tint, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(13.dp))
                    Text(
                        r.title, fontSize = 14.5.sp, color = c.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(r.category, fontSize = 11.5.sp, color = c.onSurfaceVariant.copy(alpha = 0.7f))
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Direction B — Expressive cards. Big, rounded, colourful, friendly.
    // Larger touch targets, a filled tile per row, category as a pill.
    // ---------------------------------------------------------------------
    @Composable
    private fun DirectionB() {
        val c = MaterialTheme.colorScheme
        Column(
            Modifier
                .fillMaxWidth()
                .padding(10.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xFF111114))
                .padding(10.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = F3tchTints.Amber, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text("inv", fontSize = 17.sp, color = c.onSurface)
            }
            Spacer(Modifier.height(10.dp))
            rows.forEach { r ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.045f))
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                            .background(r.tint.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(r.icon, null, tint = r.tint, modifier = Modifier.size(21.dp)) }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            r.title, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                            color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(r.meta, fontSize = 12.5.sp, color = c.onSurfaceVariant)
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Direction C — Editorial. No tiles, no boxes. Hierarchy entirely from
    // type weight and a hairline rule. Colour appears only as a 3dp spine on
    // the left of each row. Reference points: Linear, Things.
    // ---------------------------------------------------------------------
    @Composable
    private fun DirectionC() {
        val c = MaterialTheme.colorScheme
        Column(
            Modifier
                .fillMaxWidth()
                .padding(10.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0A0A0B))
                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                .padding(vertical = 6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("inv", fontSize = 26.sp, fontWeight = FontWeight.Light, color = c.onSurface)
                Spacer(Modifier.weight(1f))
                Text("4 results", fontSize = 12.sp, color = c.onSurfaceVariant)
            }
            rows.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().height(58.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(3.dp).height(26.dp).background(r.tint))
                    Spacer(Modifier.width(17.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            r.title, fontSize = 15.5.sp, fontWeight = FontWeight.Medium,
                            color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${r.category.uppercase()}  ·  ${r.meta}",
                            fontSize = 11.sp, color = c.onSurfaceVariant, letterSpacing = 0.4.sp,
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                }
            }
        }
    }

    @Test
    fun `direction A command palette`() = render("direction-A-command-palette.png") { DirectionA() }

    @Test
    fun `direction B expressive cards`() = render("direction-B-expressive-cards.png") { DirectionB() }

    @Test
    fun `direction C editorial`() = render("direction-C-editorial.png") { DirectionC() }

    private fun render(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            F3tchTheme(darkTheme = true) {
                // Over a photo-ish backdrop, because that is where the
                // overlay actually lives.
                Box(
                    Modifier.fillMaxSize().background(Color(0xFF241F1B)),
                    contentAlignment = Alignment.BottomCenter,
                ) { content() }
            }
        }
        capture(name)
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/design-renders").apply { mkdirs() }
        File(dir, name).outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
