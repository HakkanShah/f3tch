package com.f3tch

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.f3tch.core.designsystem.component.F3tchChip
import com.f3tch.core.designsystem.component.F3tchSearchField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import com.f3tch.core.designsystem.icon.F3tchIcons
import com.f3tch.feature.overlay.OverlayPanel
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.designsystem.theme.F3tchTints
import com.f3tch.core.designsystem.theme.F3tchTheme
import com.f3tch.ui.RowDivider
import com.f3tch.ui.SettingRow
import com.f3tch.ui.SettingsGroup
import com.f3tch.core.model.IconRef
import com.f3tch.core.model.LaunchAction
import com.f3tch.core.model.ResultCategory
import com.f3tch.core.model.SearchPhase
import com.f3tch.core.model.SearchQuery
import com.f3tch.core.model.SearchResult
import com.f3tch.core.model.SourceId
import com.f3tch.core.search.ResultSection
import com.f3tch.core.search.SearchResults
import com.f3tch.core.search.SectionLayout
import com.f3tch.feature.search.SearchPanel
import com.f3tch.ui.SettingsSectionLabel
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import com.f3tch.ui.SourceCard
import com.f3tch.ui.SourceGridRow

/**
 * Renders the design to a PNG so it can be reviewed.
 *
 * Not an assertion test — it writes an image to `build/design-renders/` for a
 * human to look at. It exists because the first two builds shipped a UI that
 * had never been displayed: the status-bar overlap and the washed-out
 * dynamic-colour palette were both obvious on sight and invisible in code
 * review.
 *
 * A proper screenshot-diffing setup (Roborazzi) is the next step; this is the
 * cheap version that catches "does it look right at all".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = F3tchApplication::class, qualifiers = "w411dp-h891dp-xhdpi")
class DesignRenderTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `render the settings surface`() {
        compose.setContent {
            F3tchTheme(darkTheme = true) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    // No brand header and no search field: the real Settings
                    // tab has neither, and rendering them here made the
                    // picture disagree with the screen it was checking.
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "Settings",
                        style = F3tchTextStyles.Wordmark,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 14.dp),
                    )
                    SettingsSectionLabel("Overlay")
                    SettingsGroup {
                        SettingRow(
                            title = "Floating bubble",
                            subtitle = "Search from any app",
                            icon = F3tchIcons.Bubble,
                            iconTint = F3tchTints.Amber,
                            checked = true,
                            onCheckedChange = {},
                        )
                        RowDivider()
                        SettingRow(
                            title = "Blur what's behind",
                            subtitle = "Off automatically in battery saver",
                            icon = F3tchIcons.Blur,
                            iconTint = F3tchTints.Teal,
                            checked = true,
                            onCheckedChange = {},
                        )
                    }
                    SettingsSectionLabel("What f3tch indexes")
                    val cards = listOf(
                        Triple("Apps", "85 items indexed", SourceId.INSTALLED_APPS),
                        Triple("App shortcuts", "Needs f3tch as home app", SourceId.APP_SHORTCUTS),
                        Triple("Files on device", "4,237 items indexed", SourceId.DEVICE_FILES),
                        Triple("Documents & folders", "Indexing 1 folder", SourceId.INDEXED_FOLDERS),
                        Triple("Contacts", "336 items indexed", SourceId.CONTACTS),
                        Triple("Call history", "143 items indexed", SourceId.CALL_LOG),
                        Triple("Content in apps", "On for 64 apps", SourceId.IN_APP_CONTENT),
                        Triple("Settings & actions", "30 items indexed", SourceId.SYSTEM_ACTIONS),
                    )
                    cards.chunked(2).forEach { row ->
                        SourceGridRow(modifier = Modifier.padding(bottom = 10.dp)) { cell ->
                            row.forEach { (title, sub, id) ->
                                val chevron = id == SourceId.INDEXED_FOLDERS ||
                                    id == SourceId.IN_APP_CONTENT
                                SourceCard(
                                    title = title,
                                    subtitle = sub,
                                    icon = F3tchIcons.forSource(id),
                                    iconTint = F3tchIcons.tintFor(id),
                                    checked = if (chevron) null else true,
                                    onCheckedChange = if (chevron) null else ({ _: Boolean -> }),
                                    onClick = if (chevron) ({ }) else null,
                                    modifier = cell,
                                )
                            }
                        }
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.height(6.dp))
                    SettingsSectionLabel("Battery")
                    androidx.compose.foundation.layout.Row(
                        Modifier.padding(horizontal = 16.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    ) {
                        F3tchChip("Responsive", selected = false, onClick = {}, modifier = Modifier.weight(1f))
                        F3tchChip("Balanced", selected = true, onClick = {}, modifier = Modifier.weight(1f))
                        F3tchChip("Frugal", selected = false, onClick = {}, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        capture("settings-dark.png")
    }

    @Test
    fun `render the result list`() {
        compose.setContent {
            F3tchTheme(darkTheme = true) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    Spacer(Modifier.height(16.dp))
                    F3tchSearchField(
                        value = TextFieldValue("inv"),
                        onValueChange = {},
                        onSubmit = {},
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    SearchPanel(
                        results = sampleResults(),
                        onResultClick = {},
                        iconLoader = null,
                    )
                }
            }
        }
        capture("results-dark.png")
    }

    @Test
    fun `render the floating overlay panel`() {
        compose.setContent {
            // A stand-in for the app underneath. The overlay is never seen on
            // black — it is always on top of someone else's content, and the
            // panel has to read against that, not against a void.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFF2A2622)),
            ) {
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    OverlayPanel(
                        queryText = "inv",
                        results = sampleResults(),
                        blurActive = true,
                        hapticsEnabled = false,
                        focusEpoch = 0,
                        onResultForget = {},
                        quickActions = emptyList(),
                        quickActionCatalogue = emptyList(),
                        serviceBound = false,
                        onQuickActionsChanged = {},
                        iconLoader = null,
                        onQueryChange = {},
                        onResultClick = {},
                        onSubmit = {},
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
        capture("overlay-dark.png")
    }

    @Test
    fun `render the overlay zero state`() {
        compose.setContent {
            Box(Modifier.fillMaxSize().background(Color(0xFF2A2622))) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                    OverlayPanel(
                        queryText = "",
                        results = sampleZeroState(),
                        blurActive = true,
                        hapticsEnabled = false,
                        focusEpoch = 0,
                        onResultForget = {},
                        quickActions = emptyList(),
                        quickActionCatalogue = emptyList(),
                        serviceBound = false,
                        onQuickActionsChanged = {},
                        iconLoader = null,
                        onQueryChange = {},
                        onResultClick = {},
                        onSubmit = {},
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
        capture("overlay-zerostate.png")
    }

    /**
     * What the panel shows before anything is typed: a fixed tile row the user
     * hits from memory, then what they touched last, each row saying when.
     */
    /**
     * The overlay over a *light* app, which is where an uneven panel shows.
     * Over the dark backdrop the other renders use, a seam in the fill is
     * invisible; over a white document it is the first thing you see.
     */
    @Test
    fun `render the overlay over light content`() {
        compose.setContent {
            Box(Modifier.fillMaxSize().background(Color(0xFFD9D9D9))) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                    OverlayPanel(
                        queryText = "",
                        results = sampleZeroState(),
                        blurActive = true,
                        hapticsEnabled = false,
                        focusEpoch = 0,
                        iconLoader = null,
                        onQueryChange = {},
                        onResultClick = {},
                        onResultForget = {},
                        quickActions = emptyList(),
                        quickActionCatalogue = emptyList(),
                        serviceBound = false,
                        onQuickActionsChanged = {},
                        onSubmit = {},
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
        capture("overlay-on-light.png")
    }

    private fun sampleZeroState(): SearchResults {
        fun item(
            id: String,
            title: String,
            subtitle: String?,
            category: ResultCategory,
            source: SourceId,
            icon: IconRef,
            reason: String? = null,
        ) = SearchResult(
            id = id,
            sourceId = source,
            category = category,
            title = title,
            subtitle = subtitle,
            icon = icon,
            launch = LaunchAction.CopyText(id),
            reason = reason,
        )

        return SearchResults(
            query = SearchQuery.Empty,
            sections = persistentListOf(
                ResultSection(
                    category = ResultCategory.APPS,
                    results = persistentListOf(
                        item("t1", "WhatsApp", null, ResultCategory.APPS,
                            SourceId.INSTALLED_APPS, IconRef.Builtin("app")),
                        item("t2", "Gmail", null, ResultCategory.APPS,
                            SourceId.INSTALLED_APPS, IconRef.Builtin("app")),
                        item("t3", "Camera", null, ResultCategory.APPS,
                            SourceId.INSTALLED_APPS, IconRef.Builtin("app")),
                        item("t4", "Maps", null, ResultCategory.APPS,
                            SourceId.INSTALLED_APPS, IconRef.Builtin("app")),
                        item("t5", "Spotify", null, ResultCategory.APPS,
                            SourceId.INSTALLED_APPS, IconRef.Builtin("app")),
                    ),
                    label = "Most used",
                    layout = SectionLayout.TILES,
                ),
                ResultSection(
                    category = ResultCategory.APPS,
                    results = persistentListOf(
                        item("r1", "Invoice-2026-04.pdf", "Documents/Accounts",
                            ResultCategory.FILES, SourceId.DEVICE_FILES,
                            IconRef.Builtin("file_pdf"), reason = "2h ago"),
                        item("r2", "Priya Raman", "+44 7700 900412", ResultCategory.PEOPLE,
                            SourceId.CONTACTS, IconRef.Monogram("PR"), reason = "Yesterday"),
                        item("r3", "Standup notes", "Drive", ResultCategory.CLOUD,
                            SourceId.GOOGLE_DRIVE, IconRef.Builtin("cloud"), reason = "3d ago"),
                    ),
                    label = "Recent",
                ),
            ),
            phase = SearchPhase.LOCAL_INDEX,
            settling = false,
            totalCount = 8,
        )
    }

    private fun sampleResults(): SearchResults {
        fun row(
            id: String,
            title: String,
            subtitle: String?,
            category: ResultCategory,
            source: SourceId,
            icon: IconRef,
        ) = SearchResult(
            id = id,
            sourceId = source,
            category = category,
            title = title,
            subtitle = subtitle,
            icon = icon,
            launch = LaunchAction.CopyText(id),
            score = 1f,
        )
        return SearchResults(
            query = SearchQuery("inv", "inv", listOf("inv")),
            sections = persistentListOf(
                ResultSection(
                    ResultCategory.APPS,
                    persistentListOf(
                        row("a1", "Invoice Ninja", null, ResultCategory.APPS,
                            SourceId.INSTALLED_APPS, IconRef.Builtin("app")),
                    ),
                ),
                ResultSection(
                    ResultCategory.FILES,
                    persistentListOf(
                        row("f1", "Invoice-2026-04.pdf", "Documents/Accounts",
                            ResultCategory.FILES, SourceId.DEVICE_FILES, IconRef.Builtin("file_pdf")),
                        row("f2", "invoice-template.xlsx", "Downloads",
                            ResultCategory.FILES, SourceId.DEVICE_FILES, IconRef.Builtin("file_sheet")),
                    ),
                ),
                ResultSection(
                    ResultCategory.PEOPLE,
                    persistentListOf(
                        row("p1", "Priya Raman", "+44 7700 900412", ResultCategory.PEOPLE,
                            SourceId.CONTACTS, IconRef.Monogram("PR")),
                    ),
                ),
                ResultSection(
                    ResultCategory.CLOUD,
                    persistentListOf(
                        row("c1", "Q1 invoices (shared)", "Drive \u00b7 shared \u00b7 Dana Whitfield",
                            ResultCategory.CLOUD, SourceId.GOOGLE_DRIVE, IconRef.Builtin("cloud")),
                    ),
                ),
                ResultSection(
                    ResultCategory.WEB,
                    persistentListOf(
                        row("w1", "inv", "Search on DuckDuckGo", ResultCategory.WEB,
                            SourceId.WEB, IconRef.Builtin("web")),
                    ),
                ),
            ),
            phase = SearchPhase.LOCAL_INDEX,
            settling = false,
            totalCount = 6,
        )
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/design-renders").apply { mkdirs() }
        File(dir, name).outputStream().use { out ->
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
