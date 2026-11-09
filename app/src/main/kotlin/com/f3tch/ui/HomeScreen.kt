package com.f3tch.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.f3tch.R
import com.f3tch.core.designsystem.component.F3tchSearchField
import com.f3tch.core.designsystem.theme.F3tchTextStyles
import com.f3tch.core.model.SourceId
import com.f3tch.feature.overlay.OverlayService
import com.f3tch.feature.search.SearchPanel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color

/**
 * The in-app surface.
 *
 * ### Structure, and why it changed
 *
 * The first version was one long `verticalScroll` Column with every setting
 * stacked below the search box. Two things were wrong:
 *
 *  1. **Insets.** Status-bar padding was applied *inside* the scroll
 *     container, so content scrolled underneath the clock and signal icons.
 *     Insets now live in the fixed header and in each list's
 *     `contentPadding`, which is the only arrangement that keeps scrolled
 *     content clear of the system bars.
 *  2. **The search box was a passenger.** Typing pushed settings down the
 *     page rather than getting out of the way. The field is now pinned and
 *     the body swaps between results and settings, so the screen only ever
 *     does one job at a time.
 */
@Composable
fun HomeScreen(
    showSettings: Boolean,
    onOpenInAppIndexing: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val results by viewModel.controller.results.collectAsStateWithLifecycle()
    val queryText by viewModel.controller.query.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // OpenDocumentTree, not OpenDocument: a one-off file grant would have to
    // be re-asked for every file, whereas a tree grant survives restarts and
    // covers everything the user put inside it.
    // Launched for a result so the role can be re-read afterwards: the answer
    // is the system's to collect, not ours to assume.
    val assistantRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { viewModel.refreshDeviceState() }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let(viewModel::addIndexedFolder) }

    // Accessibility is granted in Android settings, outside this app, so the
    // only reliable moment to re-read it is when the user comes back.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshDeviceState()
        onPauseOrDispose { }
    }

    // The overlay must be (re)started when this screen returns to the
    // foreground. The user leaves to grant "display over other apps" and
    // comes back, and without this nothing would ever start the service —
    // the switch would read ON with no bubble on screen.
    OverlayAutoStart(enabled = state.settings.overlayEnabled)

    var pendingPermissionSources by remember { mutableStateOf<Set<SourceId>>(emptySet()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.any { it }) viewModel.onPermissionsGranted(pendingPermissionSources)
        pendingPermissionSources = emptySet()
    }

    var field by remember { mutableStateOf(TextFieldValue()) }
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val searching = queryText.isNotBlank()

    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(insets.calculateTopPadding()))

        // Brand header on the search tab only.
        //
        // On the settings tab it was costing about a hundred vertical dp to
        // repeat the app's own name back to someone already inside it, and
        // because it sat outside the scroller it never went away: cards
        // scrolled up and vanished under a fixed block of marketing. The
        // settings list now carries its own scrolling title instead.
        if (!showSettings) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(
                                com.f3tch.core.designsystem.R.drawable.ic_f3tch_mark,
                            ),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = F3tchTextStyles.Wordmark,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Everything on this device, one box",
                            style = F3tchTextStyles.ResultMeta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (!showSettings) F3tchSearchField(
            value = field,
            onValueChange = {
                field = it
                viewModel.controller.onQueryChange(it.text)
            },
            onSubmit = viewModel.controller::submitToWeb,
            onClear = {
                field = TextFieldValue("", TextRange.Zero)
                viewModel.controller.onQueryChange("")
            },
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(8.dp))

        // A plain swap, not a crossfade. The user caused this transition by
        // typing, so they are already looking at the field; animating the
        // body would put motion between them and the results they asked for.
        Box(Modifier.fillMaxSize()) {
            // The search tab is a search surface at every moment: with a
            // query it shows results, without one it shows the same zero
            // state the overlay does — quick actions, most used, recents.
            // It used to show the settings list here, which meant the one
            // screen people open the app for was a page of toggles.
            if (!showSettings) {
                SearchPanel(
                    results = results,
                    onResultClick = { viewModel.controller.open(it) },
                    onResultForget = { viewModel.controller.forget(it) },
                    iconLoader = viewModel.iconLoader,
                    contentPadding = PaddingValues(
                        start = 8.dp,
                        end = 8.dp,
                        top = 4.dp,
                        bottom = insets.calculateBottomPadding() + 16.dp,
                    ),
                )
            } else {
                SettingsList(
                    state = state,
                    bottomInset = insets.calculateBottomPadding(),
                    onOpenInAppIndexing = onOpenInAppIndexing,
                    onAddFolder = { folderPicker.launch(null) },
                    onRequestAssistant = {
                        AssistRole.requestIntent(context)?.let(assistantRequest::launch)
                    },
                    onSourceToggle = { sourceId, enable ->
                        viewModel.setSourceEnabled(sourceId, enable)
                        if (enable) {
                            permissionsFor(sourceId).takeIf { it.isNotEmpty() }?.let { needed ->
                                pendingPermissionSources = setOf(sourceId)
                                permissionLauncher.launch(needed.toTypedArray())
                            }
                        }
                    },
                    onOverlayToggle = { enable ->
                        viewModel.setOverlayEnabled(enable)
                        when {
                            // Already permitted: start now. Waiting for the
                            // next resume would leave the switch ON with no
                            // bubble, which is how this looked broken before.
                            enable && Settings.canDrawOverlays(context) ->
                                runCatching { OverlayService.start(context) }

                            enable -> context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.fromParts("package", context.packageName, null),
                                ),
                            )

                            else -> runCatching { OverlayService.stop(context) }
                        }
                    },
                    viewModel = viewModel,
                )
            }
        }
    }
}

/** Runtime permissions each source needs, mirrored from the source itself. */
internal fun permissionsFor(sourceId: SourceId): List<String> = when (sourceId) {
    SourceId.CONTACTS -> listOf(android.Manifest.permission.READ_CONTACTS)
    SourceId.CALL_LOG -> listOf(android.Manifest.permission.READ_CALL_LOG)
    SourceId.DEVICE_FILES ->
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            listOf(
                android.Manifest.permission.READ_MEDIA_IMAGES,
                android.Manifest.permission.READ_MEDIA_VIDEO,
                android.Manifest.permission.READ_MEDIA_AUDIO,
            )
        } else {
            listOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    else -> emptyList()
}
