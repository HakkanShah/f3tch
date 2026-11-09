package com.f3tch.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.core.content.getSystemService
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f3tch.core.common.crash.CrashReporter
import com.f3tch.core.database.dao.SourceStateDao
import com.f3tch.core.datastore.F3tchSettings
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.designsystem.icon.AppIconLoader
import com.f3tch.core.index.AppSearchIndex
import com.f3tch.core.model.BatteryProfile
import com.f3tch.core.model.SourceId
import com.f3tch.core.model.SyncOutcome
import com.f3tch.core.model.WebSearchEngine
import com.f3tch.feature.search.SearchController
import com.f3tch.feature.search.SearchControllerFactory
import com.f3tch.sync.SyncOrchestrator
import com.f3tch.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import com.f3tch.sources.accessibility.AccessibilityGrant
import android.content.Intent
import android.net.Uri
import com.f3tch.core.designsystem.glass.GlassCapability

/**
 * State for the in-app screen.
 *
 * Owns a [SearchController] on `viewModelScope` so the in-app search survives
 * rotation, and exposes the settings and per-source status that the overlay
 * cannot show.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val syncScheduler: SyncScheduler,
    private val orchestrator: SyncOrchestrator,
    private val index: AppSearchIndex,
    private val accessibilityGrant: AccessibilityGrant,
    sourceStateDao: SourceStateDao,
    controllerFactory: SearchControllerFactory,
    val iconLoader: AppIconLoader,
) : ViewModel() {

    val controller: SearchController = controllerFactory.create(viewModelScope)

    private val lastCrash = MutableStateFlow(CrashReporter.lastCrash(context))

    /**
     * Whether Android has the accessibility service switched on. Re-read on
     * resume: the user grants it by leaving for Android settings, so a value
     * captured once at construction is wrong from the moment it matters.
     */
    private val accessibilityGranted = MutableStateFlow(accessibilityGrant.isGranted())

    /**
     * Whether the compositor will actually honour a backdrop blur right now.
     *
     * Not a static capability: it is false on hardware that cannot afford it,
     * on emulators, and the moment battery saver engages. Reporting it is the
     * difference between "glass is off" and "this device will not do glass",
     * which look identical and have completely different answers.
     */
    private val glassCapability = GlassCapability(context)
    private val blurAvailable = MutableStateFlow(glassCapability.isBlurAvailable())

    /** Whether f3tch is the device assistant, i.e. owns the assist gesture. */
    private val assistantHeld = MutableStateFlow(AssistRole.isHeld(context))

    /**
     * The three facts the app does not own, carried together.
     *
     * Grouped because `combine` only has typed overloads up to five flows and
     * the vararg form past that erases every parameter to Any — which turns a
     * later reordering into a silent runtime cast failure rather than a
     * compile error. They also change together, on resume.
     */
    private data class DeviceState(
        val accessibilityGranted: Boolean,
        val blurAvailable: Boolean,
        val assistantHeld: Boolean,
    )

    private val deviceState: Flow<DeviceState> =
        combine(accessibilityGranted, blurAvailable, assistantHeld) { granted, blur, assistant ->
            DeviceState(granted, blur, assistant)
        }

    fun refreshDeviceState() {
        accessibilityGranted.value = accessibilityGrant.isGranted()
        blurAvailable.value = glassCapability.isBlurAvailable()
        assistantHeld.value = AssistRole.isHeld(context)
    }

    val uiState: StateFlow<HomeUiState> =
        combine(
            settings.settings,
            sourceStateDao.observeAll(),
            lastCrash,
            deviceState,
        ) { current, states, crash, device ->
            HomeUiState(
                settings = current,
                lastCrash = crash,
                accessibilityGranted = device.accessibilityGranted,
                blurAvailable = device.blurAvailable,
                assistantHeld = device.assistantHeld,
                sourceStatus = states.associate { entity ->
                    entity.sourceKey to SourceStatusUi(
                        documentCount = entity.documentCount,
                        lastSyncAtMillis = entity.lastSyncAtMillis,
                        outcome = entity.lastOutcome?.let { name ->
                            runCatching { SyncOutcome.valueOf(name) }.getOrNull()
                        },
                        message = entity.lastMessage,
                    )
                },
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(
                settings = F3tchSettings.Defaults,
                sourceStatus = emptyMap(),
                lastCrash = null,
            ),
        )

    fun setSourceEnabled(sourceId: SourceId, enabled: Boolean) {
        viewModelScope.launch {
            settings.setSourceEnabled(sourceId, enabled)
            // Acting immediately is the point: enabling a source should
            // populate it now, and disabling one should delete its data now,
            // not at the next scheduled pass.
            syncScheduler.syncNow(sources = setOf(sourceId), full = enabled)
        }
    }

    fun setBatteryProfile(profile: BatteryProfile) {
        viewModelScope.launch {
            settings.setBatteryProfile(profile)
            syncScheduler.schedule(profile)
        }
    }

    fun setWebSearchEngine(engine: WebSearchEngine) {
        viewModelScope.launch { settings.setWebSearchEngine(engine) }
    }

    fun setGlassEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setGlassEnabled(enabled) }
    }

    fun setHidePanelFromCapture(hide: Boolean) {
        viewModelScope.launch { settings.setHidePanelFromCapture(hide) }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setOverlayEnabled(enabled) }
    }

    fun completeOnboarding() {
        viewModelScope.launch { settings.setOnboardingComplete(true) }
    }

    /**
     * Records a folder the user picked and indexes it immediately.
     *
     * The grant is taken persistably first: without that it dies with this
     * process and the folder would silently stop being readable after the
     * next restart. Storing the URI only after the grant succeeds keeps the
     * settings list from showing folders that cannot actually be opened.
     */
    fun addIndexedFolder(treeUri: Uri) {
        viewModelScope.launch {
            val taken = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }.isSuccess
            if (!taken) return@launch

            settings.addIndexedFolder(treeUri.toString())
            // The source is off by default, like every other source that
            // reads personal content: picking a folder is the consent.
            settings.setSourceEnabled(SourceId.INDEXED_FOLDERS, true)
            syncScheduler.syncNow(sources = setOf(SourceId.INDEXED_FOLDERS), full = true)
        }
    }

    /** Forgets a folder, releases the grant, and drops what it contributed. */
    fun removeIndexedFolder(treeUri: String) {
        viewModelScope.launch {
            settings.removeIndexedFolder(treeUri)
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    Uri.parse(treeUri),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            // A re-sync is what removes the documents: the source clears its
            // namespace and re-walks whatever roots remain.
            syncScheduler.syncNow(sources = setOf(SourceId.INDEXED_FOLDERS), full = true)
        }
    }

    /**
     * The only switch in f3tch that changes what leaves the phone rather than
     * what the app does with what is already on it, which is why its row says
     * so in as many words.
     */
    fun setWebSuggestionsEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setWebSuggestionsEnabled(enabled) }
    }

    fun setQuickActions(ids: List<String>) {
        viewModelScope.launch { settings.setQuickActions(ids) }
    }

    fun syncNow() {
        viewModelScope.launch { syncScheduler.syncNow(full = false) }
    }

    /** Permission just granted: index that source straight away. */
    fun onPermissionsGranted(sources: Set<SourceId>) {
        if (sources.isEmpty()) return
        viewModelScope.launch { syncScheduler.syncNow(sources = sources, full = true) }
    }

    fun wipeIndex() {
        viewModelScope.launch { orchestrator.wipeEverything() }
    }

    fun copyCrashReport() {
        val report = lastCrash.value ?: return
        val clipboard: ClipboardManager = context.getSystemService() ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText("f3tch crash", report))
    }

    fun clearCrashReport() {
        CrashReporter.clear(context)
        lastCrash.value = null
    }

    suspend fun storageBytes(): Long = runCatching { index.storageBytes() }.getOrDefault(0L)
}

data class HomeUiState(
    val settings: F3tchSettings,
    val sourceStatus: Map<String, SourceStatusUi>,
    /** Stack trace from the previous run, if it ended in a crash. */
    val lastCrash: String?,
    /** Whether Android itself has the accessibility service switched on. */
    val accessibilityGranted: Boolean = false,
    /** Whether the compositor will honour a backdrop blur right now. */
    val blurAvailable: Boolean = false,
    /** Whether f3tch holds the assistant role, i.e. owns the assist gesture. */
    val assistantHeld: Boolean = false,
) {
    /**
     * What to say under "Blur what's behind".
     *
     * The switch alone could not distinguish "you turned this off" from "this
     * device will not do it" from "battery saver killed it", which look the
     * same on screen and have completely different fixes.
     */
    val blurStatus: String
        get() = when {
            !settings.glassEnabled -> "Off"
            blurAvailable -> "On \u2014 blurring what is behind the panel"
            else -> "Unavailable right now \u2014 battery saver, or this device cannot blur"
        }

    /**
     * What to say under "Content inside apps" on the settings list.
     *
     * Names the one step that is actually missing. The previous wording read
     * "On for 3 app(s)" from stored preferences alone, which is true of f3tch
     * and says nothing about whether Android ever bound the service — so the
     * row claimed to be working while nothing was being read.
     */
    val inAppStatus: String
        get() = when {
            !settings.inAppIndexingEnabled -> "Off"
            !accessibilityGranted -> "Needs accessibility access in Android settings"
            settings.inAppAllowlist.isEmpty() -> "No apps chosen yet \u2014 nothing is being read"
            else -> "On for ${settings.inAppAllowlist.size} app(s)"
        }
}

data class SourceStatusUi(
    val documentCount: Int,
    val lastSyncAtMillis: Long,
    val outcome: SyncOutcome?,
    val message: String?,
)
