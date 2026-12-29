package io.github.nrshafi.kerf.shell.hub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.plugin.KerfTool
import io.github.nrshafi.kerf.core.plugin.ToolRegistry
import io.github.nrshafi.kerf.core.storage.AppPreferencesRepository
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.ExternalStorageStats
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HubUiState(
    val isEditMode: Boolean = false,
    val orderedAllTools: List<KerfTool> = emptyList(),
    val visibleTools: List<KerfTool> = emptyList(),
    val hiddenToolIds: Set<String> = emptySet(),
    val pinnedStartToolId: String? = null,
    val storageStats: ExternalStorageStats = ExternalStorageStats(totalBytes = 0L, freeBytes = 0L),
    val canHideMoreTools: Boolean = true,
)

class HubViewModel(
    private val preferencesRepository: AppPreferencesRepository,
    private val toolRegistry: ToolRegistry,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val isEditMode = MutableStateFlow(false)
    private val storageStats = MutableStateFlow(ExternalStorageStats(totalBytes = 0L, freeBytes = 0L))

    val uiState: StateFlow<HubUiState> = combine(
        preferencesRepository.preferencesFlow,
        isEditMode,
        storageStats,
    ) { prefs, editMode, stats ->
        val ordered = toolRegistry.orderedTools(prefs.toolOrderIds)
        val visible = toolRegistry.visibleTools(prefs.toolOrderIds, prefs.hiddenToolIds)
        val validHidden = prefs.hiddenToolIds.intersect(ordered.map { it.id }.toSet())
        val validPinned = toolRegistry.resolvePinnedStartTool(prefs.pinnedStartToolId, validHidden)?.id
        HubUiState(
            isEditMode = editMode,
            orderedAllTools = ordered,
            visibleTools = visible,
            hiddenToolIds = validHidden,
            pinnedStartToolId = validPinned,
            storageStats = stats,
            canHideMoreTools = visible.size > 1,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HubUiState(
            orderedAllTools = toolRegistry.tools,
            visibleTools = toolRegistry.tools,
        ),
    )

    init {
        refreshStorageStats()
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            val stats = withContext(dispatchers.io) {
                StoragePermissionHelper.getExternalStorageStats()
            }
            storageStats.value = stats
        }
    }

    fun toggleEditMode() {
        isEditMode.value = !isEditMode.value
    }

    fun moveTool(toolId: String, delta: Int) {
        viewModelScope.launch {
            val current = uiState.value.orderedAllTools.map { it.id }
            val updated = toolRegistry.moveTool(current, toolId, delta)
            preferencesRepository.setToolOrderIds(updated)
        }
    }

    fun toggleToolVisibility(toolId: String) {
        viewModelScope.launch {
            val currentPrefs = preferencesRepository.readCurrentPreferences()
            val updatedHidden = toolRegistry.toggleVisibility(currentPrefs.hiddenToolIds, toolId)
            preferencesRepository.setHiddenToolIds(updatedHidden)
            if (currentPrefs.pinnedStartToolId == toolId && toolId in updatedHidden) {
                preferencesRepository.setPinnedStartToolId(null)
            }
        }
    }

    fun togglePinnedStartTool(toolId: String) {
        viewModelScope.launch {
            val currentPrefs = preferencesRepository.readCurrentPreferences()
            if (currentPrefs.pinnedStartToolId == toolId) {
                preferencesRepository.setPinnedStartToolId(null)
            } else {
                val updatedHidden = currentPrefs.hiddenToolIds - toolId
                if (updatedHidden != currentPrefs.hiddenToolIds) {
                    preferencesRepository.setHiddenToolIds(updatedHidden)
                }
                preferencesRepository.setPinnedStartToolId(toolId)
            }
        }
    }

    class Factory(
        private val preferencesRepository: AppPreferencesRepository,
        private val toolRegistry: ToolRegistry,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return HubViewModel(preferencesRepository, toolRegistry, dispatchers) as T
        }
    }
}
