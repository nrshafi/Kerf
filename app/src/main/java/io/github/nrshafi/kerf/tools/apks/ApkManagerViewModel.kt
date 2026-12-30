package io.github.nrshafi.kerf.tools.apks

import android.app.Application
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.core.storage.TrashMoveResult
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ApkManagerViewModel(
    private val application: Application,
    private val trashManager: TrashManager,
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
    private val isPathExcluded: (Path) -> Boolean,
) : ViewModel() {

    private val scanner = ApkScanner(isPathExcluded = isPathExcluded)
    private val _uiState = MutableStateFlow(ApkManagerUiState())
    val uiState: StateFlow<ApkManagerUiState> = _uiState.asStateFlow()

    private var hasScannedLocal = false
    private var hasLoadedInstalled = false

    init {
        onResumeCheckPermission()
    }

    fun onResumeCheckPermission() {
        val hasAccess = StoragePermissionHelper.hasAllFilesAccess()
        _uiState.update { it.copy(hasAllFilesAccess = hasAccess) }
        if (hasAccess && !hasScannedLocal) {
            scanLocalApks()
        }
        if (!hasLoadedInstalled) {
            loadInstalledApps()
        }
    }

    fun setActiveTab(tab: ApkManagerTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == ApkManagerTab.EXPORT_INSTALLED && !hasLoadedInstalled) {
            loadInstalledApps()
        }
    }

    fun setLocalFilter(filter: ApkLocalFilter) {
        _uiState.update { it.copy(localFilter = filter) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleShowSystemApps() {
        _uiState.update { it.copy(showSystemApps = !it.showSystemApps) }
    }

    fun scanLocalApks() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.update { it.copy(hasAllFilesAccess = false, localApks = emptyList()) }
            return
        }
        hasScannedLocal = true
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningLocal = true, errorMessage = null) }
            try {
                val base = Environment.getExternalStorageDirectory().toPath()
                val roots = listOf(
                    base.resolve("Download"),
                    base.resolve("Documents"),
                    base.resolve("Android/media"),
                )
                val items = withContext(dispatchers.io) {
                    scanner.scanLocalApks(application.packageManager, roots)
                }
                _uiState.update {
                    it.copy(
                        isScanningLocal = false,
                        localApks = items,
                        selectedLocalPaths = emptySet(),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update { it.copy(isScanningLocal = false, errorMessage = ex.message ?: "Scan failed") }
            }
        }
    }

    fun loadInstalledApps() {
        hasLoadedInstalled = true
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingInstalled = true) }
            val apps = withContext(dispatchers.io) {
                try {
                    ApkExporter.listInstalledApps(application.packageManager)
                } catch (_: Exception) {
                    emptyList()
                }
            }
            _uiState.update { it.copy(isLoadingInstalled = false, installedApps = apps) }
        }
    }

    fun toggleLocalSelection(path: String) {
        _uiState.update { current ->
            val updated = if (path in current.selectedLocalPaths) {
                current.selectedLocalPaths - path
            } else {
                current.selectedLocalPaths + path
            }
            current.copy(selectedLocalPaths = updated)
        }
    }

    fun selectStaleAndInstalled() {
        _uiState.update { current ->
            val targets = current.localApks
                .filter { it.status == ApkInstallStatus.ALREADY_INSTALLED || it.status == ApkInstallStatus.OLDER_STALE }
                .map { it.path }
                .toSet()
            current.copy(selectedLocalPaths = targets)
        }
    }

    fun clearLocalSelection() {
        _uiState.update { it.copy(selectedLocalPaths = emptySet()) }
    }

    fun requestTrashSelected() {
        if (_uiState.value.selectedLocalPaths.isEmpty()) return
        _uiState.update { it.copy(showConfirmTrashDialog = true) }
    }

    fun dismissTrashDialog() {
        _uiState.update { it.copy(showConfirmTrashDialog = false) }
    }

    fun confirmTrashSelected() {
        val targets = _uiState.value.selectedLocalPaths.toList()
        if (targets.isEmpty()) return
        _uiState.update { it.copy(showConfirmTrashDialog = false, isDeleting = true) }
        viewModelScope.launch {
            var moved = 0
            val removed = mutableSetOf<String>()
            withContext(dispatchers.io) {
                targets.forEach { rawPath ->
                    if (trashManager.moveToTrash(Paths.get(rawPath)) is TrashMoveResult.Moved) {
                        moved++
                        removed.add(rawPath)
                    }
                }
            }
            _uiState.update { current ->
                current.copy(
                    localApks = current.localApks.filter { it.path !in removed },
                    selectedLocalPaths = emptySet(),
                    isDeleting = false,
                    statusMessage = "Moved $moved APK(s) to Trash",
                )
            }
        }
    }

    fun exportApp(app: InstalledAppItem) {
        viewModelScope.launch {
            _uiState.update { it.copy(exportingPackage = app.packageName, lastExport = null) }
            try {
                val outDir = if (StoragePermissionHelper.hasAllFilesAccess()) {
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "KerfAPKs").toPath()
                } else {
                    File(application.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "KerfAPKs").toPath()
                }
                val result = withContext(dispatchers.io) {
                    ApkExporter.exportToDirectory(app, outDir)
                }
                mediaScanHelper.scanPaths(listOf(result.outputPath))
                _uiState.update {
                    it.copy(
                        exportingPackage = null,
                        lastExport = result,
                        statusMessage = "Exported ${result.appLabel}",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: IOException) {
                _uiState.update {
                    it.copy(exportingPackage = null, statusMessage = ex.message ?: "Export failed")
                }
            } catch (ex: SecurityException) {
                _uiState.update {
                    it.copy(exportingPackage = null, statusMessage = ex.message ?: "Storage access denied")
                }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val application: Application,
        private val trashManager: TrashManager,
        private val mediaScanHelper: MediaScanHelper,
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (Path) -> Boolean,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ApkManagerViewModel(
                application = application,
                trashManager = trashManager,
                mediaScanHelper = mediaScanHelper,
                dispatchers = dispatchers,
                isPathExcluded = isPathExcluded,
            ) as T
        }
    }
}
