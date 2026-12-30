package io.github.nrshafi.kerf.tools.ageradar

import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.core.storage.TrashMoveResult
import java.io.IOException
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AgeRadarViewModel(
    private val trashManager: TrashManager,
    private val dispatchers: CoroutineDispatchers,
    private val isPathExcluded: (Path) -> Boolean,
) : ViewModel() {

    private val scanner = AgeRadarScanner(isPathExcluded = isPathExcluded)
    private val _uiState = MutableStateFlow<AgeRadarUiState>(AgeRadarUiState.NeedsPermission)
    val uiState: StateFlow<AgeRadarUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var hasScannedOnce = false
    private var currentMinSizeMb: Int = 25
    private var currentMinAgeDays: Int = 90
    private var currentCategory: AgeRadarCategory = AgeRadarCategory.ALL
    private var currentSort: AgeRadarSort = AgeRadarSort.LARGEST

    init {
        onResumeCheckPermission()
    }

    fun onResumeCheckPermission() {
        val granted = StoragePermissionHelper.hasAllFilesAccess()
        if (!granted) {
            scanJob?.cancel()
            _uiState.value = AgeRadarUiState.NeedsPermission
        } else if (!hasScannedOnce || _uiState.value is AgeRadarUiState.NeedsPermission) {
            startScan()
        }
    }

    fun setMinSizeMb(sizeMb: Int) {
        if (currentMinSizeMb == sizeMb && _uiState.value is AgeRadarUiState.Ready) return
        currentMinSizeMb = sizeMb
        startScan()
    }

    fun setMinAgeDays(ageDays: Int) {
        if (currentMinAgeDays == ageDays && _uiState.value is AgeRadarUiState.Ready) return
        currentMinAgeDays = ageDays
        startScan()
    }

    fun setCategoryFilter(category: AgeRadarCategory) {
        currentCategory = category
        val current = _uiState.value as? AgeRadarUiState.Ready ?: return
        _uiState.value = current.copy(categoryFilter = category)
    }

    fun setSortOrder(sort: AgeRadarSort) {
        currentSort = sort
        val current = _uiState.value as? AgeRadarUiState.Ready ?: return
        _uiState.value = current.copy(sort = sort)
    }

    fun startScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = AgeRadarUiState.NeedsPermission
            return
        }
        hasScannedOnce = true
        scanJob?.cancel()
        val sizeBytes = currentMinSizeMb.toLong() * 1_000_000L
        val ageDays = currentMinAgeDays
        scanJob = viewModelScope.launch {
            _uiState.value = AgeRadarUiState.Scanning(scannedFiles = 0, matchedFiles = 0)
            try {
                val root = Environment.getExternalStorageDirectory().toPath()
                val result = withContext(dispatchers.io) {
                    scanner.scan(root, sizeBytes, ageDays) { scanned, matched ->
                        _uiState.value = AgeRadarUiState.Scanning(scanned, matched)
                    }
                }
                _uiState.value = AgeRadarUiState.Ready(
                    result = result,
                    minSizeMb = currentMinSizeMb,
                    minAgeDays = currentMinAgeDays,
                    categoryFilter = currentCategory,
                    sort = currentSort,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: IOException) {
                _uiState.value = AgeRadarUiState.Error(ex.message ?: "Unable to scan storage")
            } catch (ex: SecurityException) {
                _uiState.value = AgeRadarUiState.Error(ex.message ?: "Storage access denied")
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        _uiState.value = AgeRadarUiState.Ready(
            result = AgeRadarScanResult(emptyList(), totalBytes = 0L, scannedFiles = 0, skippedSymlinks = 0),
            minSizeMb = currentMinSizeMb,
            minAgeDays = currentMinAgeDays,
            categoryFilter = currentCategory,
            sort = currentSort,
            statusMessage = "Scan cancelled",
        )
    }

    fun toggleSelection(path: String) {
        val current = _uiState.value as? AgeRadarUiState.Ready ?: return
        val updated = if (path in current.selectedPaths) {
            current.selectedPaths - path
        } else {
            current.selectedPaths + path
        }
        _uiState.value = current.copy(selectedPaths = updated)
    }

    fun selectVisible() {
        val current = _uiState.value as? AgeRadarUiState.Ready ?: return
        _uiState.value = current.copy(
            selectedPaths = current.selectedPaths + current.visibleItems.map { it.path },
        )
    }

    fun clearSelection() {
        val current = _uiState.value as? AgeRadarUiState.Ready ?: return
        _uiState.value = current.copy(selectedPaths = emptySet())
    }

    fun requestMoveToTrash() {
        val current = _uiState.value as? AgeRadarUiState.Ready ?: return
        if (current.selectedPaths.isEmpty()) return
        _uiState.value = current.copy(showConfirmDialog = true)
    }

    fun dismissConfirmDialog() {
        val current = _uiState.value as? AgeRadarUiState.Ready ?: return
        _uiState.value = current.copy(showConfirmDialog = false)
    }

    fun confirmMoveToTrash() {
        val current = _uiState.value as? AgeRadarUiState.Ready ?: return
        val targets = current.selectedPaths.toList()
        if (targets.isEmpty()) {
            _uiState.value = current.copy(showConfirmDialog = false)
            return
        }
        _uiState.value = current.copy(showConfirmDialog = false, isMoving = true)
        viewModelScope.launch {
            var movedCount = 0
            var skippedCount = 0
            val movedPaths = mutableSetOf<String>()
            withContext(dispatchers.io) {
                for (rawPath in targets) {
                    val result = trashManager.moveToTrash(Paths.get(rawPath))
                    if (result is TrashMoveResult.Moved) {
                        movedCount++
                        movedPaths.add(rawPath)
                    } else {
                        skippedCount++
                    }
                }
            }
            val remaining = current.result.items.filter { it.path !in movedPaths }
            val message = buildString {
                append("Moved $movedCount file")
                if (movedCount != 1) append("s")
                append(" to Trash")
                if (skippedCount > 0) append(" ($skippedCount skipped)")
            }
            _uiState.value = current.copy(
                result = current.result.copy(
                    items = remaining,
                    totalBytes = remaining.sumOf { it.sizeBytes },
                ),
                selectedPaths = emptySet(),
                isMoving = false,
                statusMessage = message,
            )
        }
    }

    fun clearStatusMessage() {
        val current = _uiState.value as? AgeRadarUiState.Ready ?: return
        _uiState.value = current.copy(statusMessage = null)
    }

    class Factory(
        private val trashManager: TrashManager,
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (Path) -> Boolean,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AgeRadarViewModel(
                trashManager = trashManager,
                dispatchers = dispatchers,
                isPathExcluded = isPathExcluded,
            ) as T
        }
    }
}
