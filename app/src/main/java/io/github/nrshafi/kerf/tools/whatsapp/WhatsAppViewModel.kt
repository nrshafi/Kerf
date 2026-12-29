package io.github.nrshafi.kerf.tools.whatsapp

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

class WhatsAppViewModel(
    private val scanner: WhatsAppScanner,
    private val trashManager: TrashManager,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow<WhatsAppUiState>(WhatsAppUiState.Idle)
    val uiState: StateFlow<WhatsAppUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null

    init {
        checkPermissionAndScan()
    }

    fun onResumeCheckPermission() {
        val current = _uiState.value
        if (current is WhatsAppUiState.NeedsPermission && StoragePermissionHelper.hasAllFilesAccess()) {
            startScan()
        }
    }

    fun checkPermissionAndScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = WhatsAppUiState.NeedsPermission
            return
        }
        startScan()
    }

    fun startScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = WhatsAppUiState.NeedsPermission
            return
        }
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.value = WhatsAppUiState.Scanning(scannedFiles = 0, currentFolder = "WhatsApp")
            try {
                val root = Environment.getExternalStorageDirectory().toPath()
                val result = withContext(dispatchers.io) {
                    scanner.scan(root) { count, folder ->
                        _uiState.value = WhatsAppUiState.Scanning(scannedFiles = count, currentFolder = folder)
                    }
                }
                _uiState.value = WhatsAppUiState.Loaded(
                    allItems = result.items,
                    detectedAccounts = result.detectedAccounts,
                    scannedRoots = result.scannedRoots,
                    skippedCount = result.skippedCount,
                    selectedPaths = emptySet(),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                _uiState.value = WhatsAppUiState.Error("Failed to scan WhatsApp folders: ${ex.message ?: "I/O error"}")
            } catch (ex: SecurityException) {
                _uiState.value = WhatsAppUiState.Error("Permission denied: ${ex.message ?: "check All files access"}")
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        if (_uiState.value is WhatsAppUiState.Scanning) {
            _uiState.value = WhatsAppUiState.Idle
        }
    }

    fun setAccountFilter(account: WhatsAppAccount?) {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        _uiState.value = state.copy(accountFilter = account)
    }

    fun setActiveTab(tab: WhatsAppCleanupTab) {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        _uiState.value = state.copy(activeTab = tab)
    }

    fun setLargeVideoMinMb(megabytes: Int) {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        _uiState.value = state.copy(largeVideoMinBytes = megabytes.toLong() * 1024L * 1024L)
    }

    fun setAgeBucketFilter(bucket: WhatsAppAgeBucket?) {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        _uiState.value = state.copy(ageBucketFilter = bucket)
    }

    fun toggleSelection(path: String) {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        val next = if (path in state.selectedPaths) state.selectedPaths - path else state.selectedPaths + path
        _uiState.value = state.copy(selectedPaths = next)
    }

    fun selectVisible() {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        val visiblePaths = state.visibleItems.map { it.path }.toSet()
        _uiState.value = state.copy(selectedPaths = state.selectedPaths + visiblePaths)
    }

    fun clearSelection() {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        _uiState.value = state.copy(selectedPaths = emptySet())
    }

    fun requestMoveToTrash() {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        if (state.selectedPaths.isEmpty()) return
        _uiState.value = state.copy(showConfirmTrashDialog = true)
    }

    fun dismissConfirmTrashDialog() {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        _uiState.value = state.copy(showConfirmTrashDialog = false)
    }

    fun confirmMoveToTrash() {
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
        if (state.selectedPaths.isEmpty()) {
            _uiState.value = state.copy(showConfirmTrashDialog = false)
            return
        }
        val targetPaths = state.selectedPaths
        _uiState.value = state.copy(showConfirmTrashDialog = false, isMovingToTrash = true)
        viewModelScope.launch {
            try {
                val movedPaths = LinkedHashSet<String>()
                var movedBytes = 0L
                var failedCount = 0
                withContext(dispatchers.io) {
                    for (path in targetPaths) {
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
                val message = buildString {
                    append("Moved ${movedPaths.size} item(s) to Trash (${ByteFormatter.formatDecimal(movedBytes)})")
                    if (failedCount > 0) append("; skipped $failedCount item(s)")
                }
                _uiState.value = state.copy(
                    allItems = state.allItems.filterNot { it.path in movedPaths },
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
        val state = _uiState.value as? WhatsAppUiState.Loaded ?: return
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
            return WhatsAppViewModel(
                scanner = WhatsAppScanner(isPathExcluded = isPathExcluded),
                trashManager = trashManager,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
