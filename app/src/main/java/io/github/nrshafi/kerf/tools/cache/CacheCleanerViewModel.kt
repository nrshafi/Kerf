package io.github.nrshafi.kerf.tools.cache

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.shizuku.PublicCachePathValidator
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.shizuku.ShizukuState
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CacheCleanerViewModel(
    private val application: Application,
    private val shizukuBridge: ShizukuBridge,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        CacheCleanerUiState(shizukuState = shizukuBridge.state.value),
    )
    val uiState: StateFlow<CacheCleanerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            shizukuBridge.state.collect { state ->
                _uiState.update { it.copy(shizukuState = state) }
            }
        }
    }

    fun refreshShizukuState() {
        shizukuBridge.refresh()
    }

    fun requestShizukuPermission() {
        shizukuBridge.requestPermission()
    }

    fun openShizukuApp(launchContext: Context): Boolean = shizukuBridge.openShizukuApp(launchContext)

    fun trimAllSystemCaches() {
        if (_uiState.value.isTrimmingSystem || _uiState.value.shizukuState !is ShizukuState.Ready) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTrimmingSystem = true, errorMessage = null, lastTrimMessage = null) }
            val result = shizukuBridge.withUserService { service ->
                service.trimSystemCaches(TARGET_FREE_BYTES)
            }
            result.fold(
                onSuccess = { reclaimed ->
                    val msg = if (reclaimed > 0L) {
                        "Reclaimed ${ByteFormatter.formatDecimal(reclaimed)}"
                    } else {
                        "System caches trimmed"
                    }
                    _uiState.update {
                        it.copy(
                            isTrimmingSystem = false,
                            lastTrimReclaimedBytes = reclaimed,
                            lastTrimMessage = msg,
                        )
                    }
                },
                onFailure = { ex ->
                    _uiState.update {
                        it.copy(
                            isTrimmingSystem = false,
                            errorMessage = ex.message ?: "Failed to trim system caches",
                        )
                    }
                },
            )
        }
    }

    fun scanPublicAppCaches() {
        if (_uiState.value.isScanningApps || _uiState.value.shizukuState !is ShizukuState.Ready) return
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningApps = true, errorMessage = null) }
            val result = shizukuBridge.withUserService { service ->
                service.scanPublicAppCachesJson()
            }
            result.fold(
                onSuccess = { rawJson ->
                    val items = withContext(dispatchers.default) {
                        val records = PublicCachePathValidator.decodeRecords(rawJson)
                        resolveAppLabels(records)
                    }
                    _uiState.update {
                        it.copy(
                            isScanningApps = false,
                            appCaches = items,
                            statusMessage = if (items.isEmpty()) "No public app caches found" else null,
                        )
                    }
                },
                onFailure = { ex ->
                    _uiState.update {
                        it.copy(
                            isScanningApps = false,
                            errorMessage = ex.message ?: "Failed to scan Android/data caches",
                        )
                    }
                },
            )
        }
    }

    fun toggleAppSelection(packageName: String) {
        _uiState.update { state ->
            state.copy(
                appCaches = state.appCaches.map { item ->
                    if (item.packageName == packageName) item.copy(selected = !item.selected) else item
                },
            )
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectAll() {
        _uiState.update { state ->
            val visiblePkgs = state.filteredAppCaches.map { it.packageName }.toSet()
            state.copy(
                appCaches = state.appCaches.map {
                    if (it.packageName in visiblePkgs) it.copy(selected = true) else it
                },
            )
        }
    }

    fun selectUninstalledOnly() {
        _uiState.update { state ->
            state.copy(
                appCaches = state.appCaches.map { it.copy(selected = !it.isInstalled) },
            )
        }
    }

    fun clearSelection() {
        _uiState.update { state ->
            state.copy(appCaches = state.appCaches.map { it.copy(selected = false) })
        }
    }

    fun requestCleanSelected() {
        if (_uiState.value.selectedItems.isEmpty()) return
        _uiState.update { it.copy(showConfirmCleanDialog = true) }
    }

    fun dismissConfirmCleanDialog() {
        _uiState.update { it.copy(showConfirmCleanDialog = false) }
    }

    fun confirmCleanSelected() {
        val selectedPkgs = _uiState.value.selectedItems.map { it.packageName }
        if (selectedPkgs.isEmpty()) return
        _uiState.update { it.copy(showConfirmCleanDialog = false, isDeletingApps = true, errorMessage = null) }

        viewModelScope.launch {
            val result = shizukuBridge.withUserService { service ->
                service.deletePublicAppCaches(selectedPkgs.toTypedArray())
            }
            result.fold(
                onSuccess = { reclaimed ->
                    val cleanedSet = selectedPkgs.toSet()
                    _uiState.update { state ->
                        state.copy(
                            isDeletingApps = false,
                            appCaches = state.appCaches.filterNot { it.packageName in cleanedSet },
                            statusMessage = "Cleaned ${selectedPkgs.size} app cache(s) (${ByteFormatter.formatDecimal(reclaimed)})",
                        )
                    }
                },
                onFailure = { ex ->
                    _uiState.update {
                        it.copy(
                            isDeletingApps = false,
                            errorMessage = ex.message ?: "Failed to clean selected caches",
                        )
                    }
                },
            )
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun resolveAppLabels(
        records: List<io.github.nrshafi.kerf.core.shizuku.PublicAppCacheRecord>,
    ): List<AppCacheItem> {
        val pm = application.packageManager
        return records.map { record ->
            var label = record.packageName
            var iconBitmap: ImageBitmap? = null
            var isInstalled = true
            try {
                val appInfo = pm.getApplicationInfo(record.packageName, 0)
                label = pm.getApplicationLabel(appInfo).toString().ifBlank { record.packageName }
                iconBitmap = runCatching {
                    pm.getApplicationIcon(appInfo).toBitmap(width = 72, height = 72).asImageBitmap()
                }.getOrNull()
            } catch (_: PackageManager.NameNotFoundException) {
                isInstalled = false
            }
            AppCacheItem(
                packageName = record.packageName,
                label = label,
                iconBitmap = iconBitmap,
                isInstalled = isInstalled,
                cacheBytes = record.cacheBytes,
                fileCount = record.fileCount,
                selected = false,
            )
        }
    }

    class Factory(
        private val application: Application,
        private val shizukuBridge: ShizukuBridge,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CacheCleanerViewModel(application, shizukuBridge, dispatchers) as T
        }
    }

    private companion object {
        const val TARGET_FREE_BYTES = 9_999_999_999_999L
    }
}
