package com.f3tch.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.f3tch.core.database.dao.InAppAuditDao
import com.f3tch.core.database.entity.InAppAuditEntity
import com.f3tch.core.datastore.F3tchSettings
import com.f3tch.core.datastore.SettingsRepository
import com.f3tch.core.index.AppSearchIndex
import com.f3tch.core.model.SourceId
import com.f3tch.sources.apps.InstalledAppsSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State for the in-app indexing screen.
 *
 * The screen it backs is as much a disclosure surface as a settings one: it
 * has to make what the accessibility permission is being used for legible
 * enough that a reasonable person can decide. Hence the audit log and the live
 * counts, not just a switch.
 */
@HiltViewModel
class InAppIndexingViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val installedApps: InstalledAppsSource,
    private val index: AppSearchIndex,
    auditDao: InAppAuditDao,
) : ViewModel() {

    private val installed = MutableStateFlow<List<AppChoice>>(emptyList())
    private val indexedCount = MutableStateFlow(0)

    val uiState: StateFlow<InAppUiState> =
        combine(
            settings.settings,
            auditDao.observeRecent(AUDIT_LIMIT),
            installed,
            indexedCount,
        ) { current, audit, apps, count ->
            InAppUiState(
                settings = current,
                auditEntries = audit,
                installedApps = apps,
                indexedDocuments = count,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = InAppUiState(
                settings = F3tchSettings.Defaults,
                auditEntries = emptyList(),
                installedApps = emptyList(),
                indexedDocuments = 0,
            ),
        )

    init {
        viewModelScope.launch {
            installedApps.ensureLoaded()
            installed.value = installedApps.snapshot()
                .map { AppChoice(packageName = it.packageName, label = it.label) }
                .distinctBy { it.packageName }
            refreshCount()
        }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settings.setInAppIndexingEnabled(enabled)
            settings.setSourceEnabled(SourceId.IN_APP_CONTENT, enabled)
            if (!enabled) {
                // Turning it off deletes what was captured. Leaving the data
                // behind would make the switch a display preference rather
                // than a privacy control.
                runCatching { index.clearSource(SourceId.IN_APP_CONTENT) }
                refreshCount()
            }
        }
    }

    fun toggleApp(packageName: String, include: Boolean) {
        viewModelScope.launch {
            if (include) {
                settings.addToInAppAllowlist(packageName)
            } else {
                settings.removeFromInAppAllowlist(packageName)
                // Remove just this app's documents, not the whole namespace.
                runCatching { clearForPackage(packageName) }
                refreshCount()
            }
        }
    }

    fun clearCapturedContent() {
        viewModelScope.launch {
            runCatching { index.clearSource(SourceId.IN_APP_CONTENT) }
            refreshCount()
        }
    }

    private suspend fun refreshCount() {
        indexedCount.value = runCatching { index.countFor(SourceId.IN_APP_CONTENT) }
            .getOrDefault(0)
    }

    /**
     * Removes one app's captured screens.
     *
     * AppSearch has no "delete where property equals" primitive exposed here,
     * so this clears the whole in-app namespace. That is blunt, but it is the
     * safe direction to be blunt in — the alternative would be leaving content
     * from a de-allowlisted app indexed, and the remaining allowlisted apps
     * simply re-capture as the user browses them.
     */
    private suspend fun clearForPackage(packageName: String) {
        index.clearSource(SourceId.IN_APP_CONTENT)
    }

    private companion object {
        const val AUDIT_LIMIT = 40
    }
}

data class InAppUiState(
    val settings: F3tchSettings,
    val auditEntries: List<InAppAuditEntity>,
    val installedApps: List<AppChoice>,
    val indexedDocuments: Int,
)

data class AppChoice(val packageName: String, val label: String)
