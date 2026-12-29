package io.github.nrshafi.kerf.tools.duplicates

import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.core.storage.TrashMoveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Paths

class DuplicatesViewModel(
    private val scanner: DuplicateScanner,
    private val trashManager: TrashManager,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow<DuplicatesUiState>(DuplicatesUiState.Idle)
    val uiState: StateFlow<DuplicatesUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null

    init {
        checkPermissionAndScan()
    }

    fun onResumeCheckPermission() {
        val current = _uiState.value
        if (current is DuplicatesUiState.NeedsPermission && StoragePermissionHelper.hasAllFilesAccess()) {
            startScan()
        }
    }

    fun checkPermissionAndScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = DuplicatesUiState.NeedsPermission
            return
        }
        startScan()
    }

    fun startScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = DuplicatesUiState.NeedsPermission
            return
        }
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.value = DuplicatesUiState.Scanning(
                DuplicateScanProgress(
                    stage = DuplicateScanStage.WALKING_SIZES,
                    scannedFiles = 0,
                    candidateFiles = 0,
                    hashedFiles = 0,
                    groupsFound = 0,
                    skippedCount = 0,
                ),
            )
            try {
                val root = Environment.getExternalStorageDirectory().toPath()
                val result = withContext(dispatchers.io) {
                    scanner.scan(root) { progress ->
                        _uiState.value = DuplicatesUiState.Scanning(progress)
                    }
                }
                _uiState.value = DuplicatesUiState.Loaded(
                    groups = result.groups,
                    scannedFiles = result.scannedFiles,
                    skippedCount = result.skippedCount,
                    selectedPaths = emptySet(),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                _uiState.value = DuplicatesUiState.Error("Duplicate scan failed: ${ex.message ?: "I/O error"}")
            } catch (ex: SecurityException) {
                _uiState.value = DuplicatesUiState.Error("Permission denied: ${ex.message ?: "check All files access"}")
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        if (_uiState.value is DuplicatesUiState.Scanning) {
            _uiState.value = DuplicatesUiState.Idle
        }
    }

    fun toggleFileSelection(groupSha256: String, path: String) {
        val state = _uiState.value as? DuplicatesUiState.Loaded ?: return
        val outcome = DuplicateSelectionGuard.toggleSelection(
            groups = state.groups,
            currentSelected = state.selectedPaths,
            groupId = groupSha256,
            path = path,
        )
        _uiState.value = state.copy(
            selectedPaths = outcome.selectedPaths,
            statusMessage = if (outcome.blockedLastCopy) {
                "At least one copy in every duplicate group must be kept"
            } else {
                state.statusMessage
            },
        )
    }

    fun selectKeepOldest() {
        val state = _uiState.value as? DuplicatesUiState.Loaded ?: return
        _uiState.value = state.copy(
            selectedPaths = DuplicateSelectionGuard.selectKeepOldest(state.groups),
        )
    }

    fun selectKeepNewest() {
        val state = _uiState.value as? DuplicatesUiState.Loaded ?: return
        _uiState.value = state.copy(
            selectedPaths = DuplicateSelectionGuard.selectKeepNewest(state.groups),
        )
    }

    fun clearSelection() {
        val state = _uiState.value as? DuplicatesUiState.Loaded ?: return
        _uiState.value = state.copy(selectedPaths = emptySet())
    }

    fun requestMoveToTrash() {
        val state = _uiState.value as? DuplicatesUiState.Loaded ?: return
        val sanitized = DuplicateSelectionGuard.sanitizeForDeletion(state.groups, state.selectedPaths)
        if (sanitized.isEmpty()) return
        _uiState.value = state.copy(selectedPaths = sanitized, showConfirmTrashDialog = true)
    }

    fun dismissConfirmTrashDialog() {
        val state = _uiState.value as? DuplicatesUiState.Loaded ?: return
        _uiState.value = state.copy(showConfirmTrashDialog = false)
    }

    fun confirmMoveToTrash() {
        val state = _uiState.value as? DuplicatesUiState.Loaded ?: return
        val safePaths = DuplicateSelectionGuard.sanitizeForDeletion(state.groups, state.selectedPaths)
        if (safePaths.isEmpty()) {
            _uiState.value = state.copy(showConfirmTrashDialog = false)
            return
        }
        _uiState.value = state.copy(showConfirmTrashDialog = false, isMovingToTrash = true)
        viewModelScope.launch {
            try {
                val movedPaths = LinkedHashSet<String>()
                var movedBytes = 0L
                var failedCount = 0
                withContext(dispatchers.io) {
                    for (path in safePaths) {
                        when (val result = trashManager.moveToTrash(Paths.get(path))) {
                            is TrashMoveResult.Moved -> {
                                movedPaths.add(path)
                                movedBytes += result.entry.sizeBytes
                            }
                            is TrashMoveResult.SkippedSymlink,
                            is TrashMoveResult.Rejected,
                            -> failedCount++
                        }
                    }
                }
                val updatedGroups = state.groups.mapNotNull { group ->
                    val remaining = group.files.filterNot { it.path in movedPaths }
                    if (remaining.size >= 2) group.copy(files = remaining) else null
                }
                val message = buildString {
                    append("Moved ${movedPaths.size} duplicate(s) to Trash (${ByteFormatter.formatDecimal(movedBytes)})")
                    if (failedCount > 0) append("; skipped $failedCount item(s)")
                }
                _uiState.value = state.copy(
                    groups = updatedGroups,
                    selectedPaths = emptySet(),
                    isMovingToTrash = false,
                    statusMessage = message,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                _uiState.value = state.copy(
                    isMovingToTrash = false,
                    statusMessage = "Move to Trash failed: ${ex.message ?: "I/O error"}",
                )
            } catch (ex: SecurityException) {
                _uiState.value = state.copy(
                    isMovingToTrash = false,
                    statusMessage = "Move to Trash denied: ${ex.message ?: "permission denied"}",
                )
            }
        }
    }

    fun clearStatusMessage() {
        val state = _uiState.value as? DuplicatesUiState.Loaded ?: return
        _uiState.value = state.copy(statusMessage = null)
    }

    override fun onCleared() {
        scanJob?.cancel()
    }

    class Factory(
        private val trashManager: TrashManager,
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (java.nio.file.Path) -> Boolean = { false },
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DuplicatesViewModel(
                scanner = DuplicateScanner(isPathExcluded = isPathExcluded),
                trashManager = trashManager,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
