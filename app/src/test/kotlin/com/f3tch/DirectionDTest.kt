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
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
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
 * Direction D: A's density with C's typography.
 *
 * The category moves out of every row and into a section header shown once,
 * which is what killed A's repetitive right rail. Colour appears on the header
 * rather than being sprayed across four tinted tiles, which is what made B
 * muddy. Rows are 48dp so they stay a real hit target.
 *
 * D1 and D2 differ only in how a row is anchored: a tinted glyph, or a colour
 * spine. Everything else is shared.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = F3tchApplication::class, qualifiers = "w411dp-h891dp-xhdpi")
class DirectionDTest {

    @get:Rule val compose = createComposeRule()

    private val panel = Color(0xFF0A0A0B)
    private val hairline = Color.White.copy(alpha = 0.08f)

    private data class Item(val title: String, val meta: String, val icon: ImageVector)
    private data class Section(val label: String, val tint: Color, val items: List<Item>)

    private val sections = listOf(
        Section(
            "Apps", F3tchTints.Amber,
            listOf(Item("Invoice Ninja", "Opened 2h ago", Icons.Rounded.Apps)),
        ),
        Section(
            "Files", F3tchTints.Clay,
            listOf(
                Item("Invoice-2026-04.pdf", "Documents/Accounts · 240 KB", Icons.Rounded.Description),
                Item("invoice-template.xlsx", "Downloads · 18 KB", Icons.Rounded.Description),
                Item("invoice-scan.jpg", "Pictures · 1.2 MB", Icons.Rounded.Image),
            ),
        ),
        Section(
            "People", F3tchTints.Sage,
            listOf(Item("Priya Raman", "+44 7700 900412", Icons.Rounded.Person)),
        ),
    )

    // ---- shared chrome -------------------------------------------------

    @Composable
    private fun PanelFrame(content: @Composable () -> Unit) {
        Box(
            Modifier.fillMaxSize().background(Color(0xFF241F1B)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(10.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(panel)
                    .border(1.dp, hairline, RoundedCornerShape(20.dp)),
            ) { content() }
        }
    }

    @Composable
    private fun QueryBar(text: String, trailing: String?, placeholder: Boolean = false) {
        val c = MaterialTheme.colorScheme
        Row(
            Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.Search, null,
                tint = if (placeholder) c.onSurfaceVariant.copy(alpha = 0.6f) else F3tchTints.Amber,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text, fontSize = 16.sp,
                color = if (placeholder) c.onSurfaceVariant.copy(alpha = 0.55f) else c.onSurface,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            trailing?.let {
                Text(it, fontSize = 11.5.sp, color = c.onSurfaceVariant.copy(alpha = 0.65f))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(hairline))
    }

    /** Shown once per group. This is what replaces A's per-row category rail. */
    @Composable
    private fun SectionHeader(label: String, tint: Color, count: Int?) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label.uppercase(), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.3.sp, color = tint,
            )
            Spacer(Modifier.weight(1f))
            count?.let {
                Text(
                    "$it", fontSize = 10.5.sp, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }
    }

    @Composable
    private fun ResultRow(item: Item, tint: Color, spine: Boolean) {
        val c = MaterialTheme.colorScheme
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (spine) {
                Box(Modifier.width(3.dp).height(22.dp).clip(CircleShape).background(tint))
                Spacer(Modifier.width(14.dp))
            } else {
                Icon(item.icon, null, tint = tint, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    item.title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium,
                    color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    item.meta, fontSize = 11.5.sp, color = c.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    @Composable
    private fun Results(spine: Boolean) {
        PanelFrame {
            QueryBar("invoice", "${sections.sumOf { it.items.size }} results")
            sections.forEach { s ->
                SectionHeader(s.label, s.tint, s.items.size.takeIf { it > 1 })
                s.items.forEach { ResultRow(it, s.tint, spine) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    @Test fun `D1 results glyph`() = render("direction-D1-glyph.png") { Results(spine = false) }

    @Test fun `D2 results spine`() = render("direction-D2-spine.png") { Results(spine = true) }

    // ---- zero state ----------------------------------------------------

    private data class Tile(val label: String, val letter: String, val tint: Color)

    private val mostUsed = listOf(
        Tile("WhatsApp", "W", F3tchTints.Sage),
        Tile("Gmail", "G", F3tchTints.Clay),
        Tile("Camera", "C", F3tchTints.Amber),
        Tile("Maps", "M", F3tchTints.Teal),
        Tile("Spotify", "S", F3tchTints.Sage),
    )

    @Composable
    private fun TileCell(t: Tile) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(60.dp)) {
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                    .background(t.tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(t.letter, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = t.tint)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                t.label, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }

    /**
     * The "why am I being shown this" note. A suggestion has to justify itself,
     * but quietly — as a filled chip it outweighed the title it annotated.
     */
    @Composable
    private fun Reason(text: String) {
        Text(
            text, fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            maxLines = 1,
        )
    }

    @Composable
    private fun SuggestionRow(item: Item, tint: Color, reason: String) {
        val c = MaterialTheme.colorScheme
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(item.icon, null, tint = tint, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(14.dp))
            Text(
                item.title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Reason(reason)
        }
    }

    @Test
    fun `D zero state`() = render("direction-D-zerostate.png") {
        PanelFrame {
            QueryBar("Search apps, files, people…", null, placeholder = true)

            SectionHeader("Most used", F3tchTints.Amber, null)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) { mostUsed.forEach { TileCell(it) } }

            Spacer(Modifier.height(6.dp))
            SectionHeader("Recent", F3tchTints.Clay, null)
            SuggestionRow(
                Item("Invoice-2026-04.pdf", "", Icons.Rounded.Description),
                F3tchTints.Clay, "open 3× today",
            )
            SuggestionRow(
                Item("Standup notes", "", Icons.Rounded.Description),
                F3tchTints.Clay, "edited 20m ago",
            )

            SectionHeader("Suggested", F3tchTints.Teal, null)
            SuggestionRow(
                Item("Weekly sync", "", Icons.Rounded.CalendarMonth),
                F3tchTints.Teal, "starts in 20m",
            )
            SuggestionRow(
                Item("Priya Raman", "", Icons.Rounded.Person),
                F3tchTints.Sage, "called every Fri",
            )
            Spacer(Modifier.height(10.dp))
        }
    }

    private fun render(name: String, content: @Composable () -> Unit) {
        compose.setContent { F3tchTheme(darkTheme = true) { content() } }
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/design-renders").apply { mkdirs() }
        File(dir, name).outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
