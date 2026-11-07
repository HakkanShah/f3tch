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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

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
    sourceStateDao: SourceStateDao,
    controllerFactory: SearchControllerFactory,
    val iconLoader: AppIconLoader,
) : ViewModel() {

    val controller: SearchController = controllerFactory.create(viewModelScope)

    private val lastCrash = MutableStateFlow(CrashReporter.lastCrash(context))

    val uiState: StateFlow<HomeUiState> =
        combine(
            settings.settings,
            sourceStateDao.observeAll(),
            lastCrash,
        ) { current, states, crash ->
            HomeUiState(
                settings = current,
                lastCrash = crash,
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
)

data class SourceStatusUi(
    val documentCount: Int,
    val lastSyncAtMillis: Long,
    val outcome: SyncOutcome?,
    val message: String?,
)
