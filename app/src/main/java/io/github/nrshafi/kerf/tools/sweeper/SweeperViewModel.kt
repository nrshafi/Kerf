package io.github.nrshafi.kerf.tools.sweeper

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

class SweeperViewModel(
    private val trashManager: TrashManager,
    private val dispatchers: CoroutineDispatchers,
    private val isPathExcluded: (Path) -> Boolean,
    private val isPathProtectedForDeletion: (Path) -> Boolean,
) : ViewModel() {

    private val scanner = EmptySweeperScanner(
        isPathExcluded = isPathExcluded,
        isPathProtectedForDeletion = isPathProtectedForDeletion,
    )
    private val _uiState = MutableStateFlow<SweeperUiState>(SweeperUiState.NeedsPermission)
    val uiState: StateFlow<SweeperUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var hasScannedOnce = false

    init {
        onResumeCheckPermission()
    }

    fun onResumeCheckPermission() {
        val granted = StoragePermissionHelper.hasAllFilesAccess()
        if (!granted) {
            scanJob?.cancel()
            _uiState.value = SweeperUiState.NeedsPermission
        } else if (!hasScannedOnce || _uiState.value is SweeperUiState.NeedsPermission) {
            startScan()
        }
    }

    fun startScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = SweeperUiState.NeedsPermission
            return
        }
        hasScannedOnce = true
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.value = SweeperUiState.Scanning(scannedDirs = 0, scannedFiles = 0)
            try {
                val root = Environment.getExternalStorageDirectory().toPath()
                val summary = withContext(dispatchers.io) {
                    scanner.scan(root) { dirs, files ->
                        _uiState.value = SweeperUiState.Scanning(dirs, files)
                    }
                }
                _uiState.value = SweeperUiState.Ready(summary = summary)
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: IOException) {
                _uiState.value = SweeperUiState.Error(ex.message ?: "Unable to scan storage")
            } catch (ex: SecurityException) {
                _uiState.value = SweeperUiState.Error(ex.message ?: "Storage access denied")
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        _uiState.value = SweeperUiState.Ready(
            summary = SweeperScanSummary(emptyList(), skippedCount = 0, scannedDirs = 0, scannedFiles = 0),
            statusMessage = "Scan cancelled",
        )
    }

    fun setActiveTab(tab: SweeperFilterTab) {
        val current = _uiState.value as? SweeperUiState.Ready ?: return
        _uiState.value = current.copy(activeTab = tab)
    }

    fun toggleSelection(path: String) {
        val current = _uiState.value as? SweeperUiState.Ready ?: return
        val updated = if (path in current.selectedPaths) {
            current.selectedPaths - path
        } else {
            current.selectedPaths + path
        }
        _uiState.value = current.copy(selectedPaths = updated)
    }

    fun selectVisible() {
        val current = _uiState.value as? SweeperUiState.Ready ?: return
        _uiState.value = current.copy(
            selectedPaths = current.selectedPaths + current.visibleCandidates.map { it.path },
        )
    }

    fun clearSelection() {
        val current = _uiState.value as? SweeperUiState.Ready ?: return
        _uiState.value = current.copy(selectedPaths = emptySet())
    }

    fun requestMoveToTrash() {
        val current = _uiState.value as? SweeperUiState.Ready ?: return
        if (current.selectedPaths.isEmpty()) return
        _uiState.value = current.copy(showConfirmDialog = true)
    }

    fun dismissConfirmDialog() {
        val current = _uiState.value as? SweeperUiState.Ready ?: return
        _uiState.value = current.copy(showConfirmDialog = false)
    }

    fun confirmMoveToTrash() {
        val current = _uiState.value as? SweeperUiState.Ready ?: return
        val targets = current.selectedPaths.toList()
        if (targets.isEmpty()) return
        _uiState.value = current.copy(showConfirmDialog = false, isDeleting = true)
        viewModelScope.launch {
            var moved = 0
            var skipped = 0
            val removedPaths = mutableSetOf<String>()
            withContext(dispatchers.io) {
                targets.forEach { rawPath ->
                    when (trashManager.moveToTrash(Paths.get(rawPath))) {
                        is TrashMoveResult.Moved -> {
                            moved++
                            removedPaths.add(rawPath)
                        }
                        is TrashMoveResult.SkippedSymlink,
                        is TrashMoveResult.Rejected,
                        -> skipped++
                    }
                }
            }
            val remaining = current.summary.candidates.filter { it.path !in removedPaths }
            val msg = if (skipped > 0) {
                "Moved $moved item(s) to Trash · $skipped skipped"
            } else {
                "Moved $moved item(s) to Trash"
            }
            _uiState.value = current.copy(
                summary = current.summary.copy(candidates = remaining),
                selectedPaths = emptySet(),
                isDeleting = false,
                statusMessage = msg,
            )
        }
    }

    fun clearStatusMessage() {
        val current = _uiState.value as? SweeperUiState.Ready ?: return
        _uiState.value = current.copy(statusMessage = null)
    }

    class Factory(
        private val trashManager: TrashManager,
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (Path) -> Boolean,
        private val isPathProtectedForDeletion: (Path) -> Boolean,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SweeperViewModel(
                trashManager = trashManager,
                dispatchers = dispatchers,
                isPathExcluded = isPathExcluded,
                isPathProtectedForDeletion = isPathProtectedForDeletion,
            ) as T
        }
    }
}
