package io.github.nrshafi.kerf.tools.cache

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.shizuku.BlockedScanPath
import io.github.nrshafi.kerf.core.shizuku.LeftoverFolderRecord
import io.github.nrshafi.kerf.core.shizuku.LeftoverFolderScanner
import io.github.nrshafi.kerf.core.shizuku.PublicCachePathValidator
import io.github.nrshafi.kerf.core.shizuku.ShizukuBridge
import io.github.nrshafi.kerf.core.shizuku.ShizukuState
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.core.storage.TrashMoveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.file.Path
import java.nio.file.Paths

class CacheCleanerViewModel(
    private val application: Application,
    private val shizukuBridge: ShizukuBridge,
    private val trashManager: TrashManager,
    private val dispatchers: CoroutineDispatchers,
    private val isPathExcluded: (Path) -> Boolean = { false },
    private val isPathProtectedForDeletion: (Path) -> Boolean = isPathExcluded,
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

    fun setActiveTab(tab: CacheCleanerTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun scanLeftoverFolders() {
        if (_uiState.value.isScanningLeftovers || _uiState.value.isCleaningLeftovers) return
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningLeftovers = true, errorMessage = null) }
            try {
                val installedSet = withContext(dispatchers.io) {
                    val pm = application.packageManager
                    @Suppress("DEPRECATION")
                    pm.getInstalledPackages(0).map { it.packageName }.toSet()
                }
                val storageRoot = Environment.getExternalStorageDirectory().toPath()
                val localScan = withContext(dispatchers.io) {
                    val androidPayload = LeftoverFolderScanner.scanAndroidSubdirs(
                        storageRoot = storageRoot,
                        installedPackages = installedSet,
                        viaShizuku = false,
                        isPathExcluded = isPathExcluded,
                    )
                    val topPayload = LeftoverFolderScanner.scanTopLevelLeftovers(
                        storageRoot = storageRoot,
                        installedPackages = installedSet,
                        isPathExcluded = isPathExcluded,
                    )
                    androidPayload to topPayload
                }

                val mergedByPath = LinkedHashMap<String, LeftoverFolderRecord>()
                for (record in localScan.first.items) {
                    mergedByPath[record.path] = record
                }
                for (record in localScan.second.items) {
                    mergedByPath[record.path] = record
                }

                var androidBlocked: List<BlockedScanPath> = localScan.first.blockedPaths
                val topBlocked: List<BlockedScanPath> = localScan.second.blockedPaths
                var errorMsg: String? = null

                if (_uiState.value.shizukuState is ShizukuState.Ready) {
                    val shizukuResult = shizukuBridge.withUserService { service ->
                        service.scanLeftoverFoldersJson(installedSet.toTypedArray())
                    }
                    shizukuResult.fold(
                        onSuccess = { rawJson ->
                            val decoded = withContext(dispatchers.default) {
                                LeftoverFolderScanner.decodePayload(rawJson)
                            }
                            for (record in decoded.items) {
                                val normalizedPath = try {
                                    Paths.get(record.path).toAbsolutePath().normalize()
                                } catch (_: Exception) {
                                    continue
                                }
                                if (isPathExcluded(normalizedPath)) continue
                                if (record.path !in mergedByPath) {
                                    mergedByPath[record.path] = record
                                }
                            }
                            androidBlocked = decoded.blockedPaths
                        },
                        onFailure = { ex ->
                            errorMsg = ex.message ?: "Shizuku leftover scan failed"
                        },
                    )
                }

                val finalItems = mergedByPath.values
                    .sortedByDescending { it.sizeBytes }
                    .map { LeftoverFolderItem(record = it, selected = false) }
                val finalBlocked = androidBlocked + topBlocked

                _uiState.update {
                    it.copy(
                        isScanningLeftovers = false,
                        hasScannedLeftovers = true,
                        leftovers = finalItems,
                        blockedLeftoverPaths = finalBlocked,
                        errorMessage = errorMsg,
                        statusMessage = if (finalItems.isEmpty() && finalBlocked.isEmpty()) {
                            "No leftover folders found"
                        } else {
                            null
                        },
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(
                        isScanningLeftovers = false,
                        errorMessage = ex.message ?: "Failed to scan leftover folders",
                    )
                }
            }
        }
    }

    fun toggleLeftoverSelection(path: String) {
        _uiState.update { state ->
            state.copy(
                leftovers = state.leftovers.map { item ->
                    if (item.record.path == path) item.copy(selected = !item.selected) else item
                },
            )
        }
    }

    fun clearLeftoverSelection() {
        _uiState.update { state ->
            state.copy(leftovers = state.leftovers.map { it.copy(selected = false) })
        }
    }

    fun requestCleanSelectedLeftovers() {
        if (_uiState.value.selectedLeftovers.isEmpty()) return
        _uiState.update { it.copy(showConfirmLeftoversDialog = true) }
    }

    fun dismissConfirmLeftoversDialog() {
        _uiState.update { it.copy(showConfirmLeftoversDialog = false) }
    }

    fun confirmCleanSelectedLeftovers() {
        val selected = _uiState.value.selectedLeftovers
        if (selected.isEmpty()) return
        _uiState.update { it.copy(showConfirmLeftoversDialog = false, isCleaningLeftovers = true, errorMessage = null) }

        viewModelScope.launch {
            try {
                val trashTargets = selected.filterNot { it.record.requiresShizuku }
                val shizukuTargets = selected.filter { it.record.requiresShizuku }

                val removedPaths = mutableSetOf<String>()
                var movedToTrashCount = 0
                var shizukuDeletedCount = 0
                var shizukuFreedBytes = 0L
                val errors = mutableListOf<String>()

                if (trashTargets.isNotEmpty()) {
                    withContext(dispatchers.io) {
                        for (item in trashTargets) {
                            val targetPath = try {
                                Paths.get(item.record.path)
                            } catch (_: Exception) {
                                errors.add("Invalid path: ${item.record.folderName}")
                                continue
                            }
                            if (isPathExcluded(targetPath)) {
                                errors.add("Excluded: ${item.record.folderName}")
                                continue
                            }
                            when (val result = trashManager.moveToTrash(targetPath)) {
                                is TrashMoveResult.Moved -> {
                                    removedPaths.add(item.record.path)
                                    movedToTrashCount++
                                }
                                is TrashMoveResult.SkippedSymlink -> {
                                    errors.add("Skipped symlink: ${item.record.folderName}")
                                }
                                is TrashMoveResult.Rejected -> {
                                    errors.add("${item.record.folderName}: ${result.reason}")
                                }
                            }
                        }
                    }
                }

                if (shizukuTargets.isNotEmpty()) {
                    val allowedPaths = mutableListOf<String>()
                    for (item in shizukuTargets) {
                        val targetPath = try {
                            Paths.get(item.record.path)
                        } catch (_: Exception) {
                            errors.add("Invalid path: ${item.record.folderName}")
                            continue
                        }
                        if (isPathProtectedForDeletion(targetPath)) {
                            errors.add("Excluded: ${item.record.folderName}")
                            continue
                        }
                        allowedPaths.add(item.record.path)
                    }
                    if (allowedPaths.isNotEmpty()) {
                        val res = shizukuBridge.withUserService { service ->
                            service.deleteShizukuLeftoverPaths(allowedPaths.toTypedArray())
                        }
                        if (res.isSuccess) {
                            shizukuFreedBytes = res.getOrDefault(0L)
                            shizukuDeletedCount = allowedPaths.size
                            removedPaths.addAll(allowedPaths)
                        } else {
                            val ex = res.exceptionOrNull()
                            errors.add(ex?.message ?: "Shizuku leftover delete failed")
                        }
                    }
                }

                val summaryParts = mutableListOf<String>()
                if (movedToTrashCount > 0) summaryParts.add("$movedToTrashCount moved to Trash")
                if (shizukuDeletedCount > 0) {
                    val freedText = if (shizukuFreedBytes > 0L) {
                        " (${ByteFormatter.formatDecimal(shizukuFreedBytes)})"
                    } else {
                        ""
                    }
                    summaryParts.add("$shizukuDeletedCount deleted via Shizuku$freedText")
                }

                _uiState.update { state ->
                    state.copy(
                        isCleaningLeftovers = false,
                        leftovers = state.leftovers.filterNot { it.record.path in removedPaths },
                        statusMessage = summaryParts.joinToString(" · ").ifEmpty { null },
                        errorMessage = errors.joinToString("\n").ifEmpty { null },
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(
                        isCleaningLeftovers = false,
                        errorMessage = ex.message ?: "Failed to clean leftover folders",
                    )
                }
            }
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
        private val trashManager: TrashManager,
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (Path) -> Boolean = { false },
        private val isPathProtectedForDeletion: (Path) -> Boolean = isPathExcluded,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CacheCleanerViewModel(
                application = application,
                shizukuBridge = shizukuBridge,
                trashManager = trashManager,
                dispatchers = dispatchers,
                isPathExcluded = isPathExcluded,
                isPathProtectedForDeletion = isPathProtectedForDeletion,
            ) as T
        }
    }

    private companion object {
        const val TARGET_FREE_BYTES = 9_999_999_999_999L
    }
}
