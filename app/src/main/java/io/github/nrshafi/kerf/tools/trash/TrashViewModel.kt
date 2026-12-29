package io.github.nrshafi.kerf.tools.trash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.core.storage.TrashRestoreResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class TrashViewModel(
    private val trashManager: TrashManager,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow<TrashUiState>(TrashUiState.Loading)
    val uiState: StateFlow<TrashUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun onResumeCheckPermission() {
        val current = _uiState.value
        if (current is TrashUiState.NeedsPermission && StoragePermissionHelper.hasAllFilesAccess()) {
            refresh()
        }
    }

    fun refresh() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = TrashUiState.NeedsPermission
            return
        }
        viewModelScope.launch {
            _uiState.value = TrashUiState.Loading
            try {
                val (entries, totalSize) = withContext(dispatchers.io) {
                    val list = trashManager.listEntries()
                    list to list.sumOf { it.sizeBytes.coerceAtLeast(0L) }
                }
                _uiState.value = TrashUiState.Loaded(
                    entries = entries,
                    totalSizeBytes = totalSize,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                _uiState.value = TrashUiState.Error("Failed to read Trash: ${ex.message ?: "I/O error"}")
            } catch (ex: SecurityException) {
                _uiState.value = TrashUiState.Error("Permission denied: ${ex.message ?: "check All files access"}")
            }
        }
    }

    fun toggleSelection(entryId: String) {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        val next = if (entryId in state.selectedIds) state.selectedIds - entryId else state.selectedIds + entryId
        _uiState.value = state.copy(selectedIds = next)
    }

    fun selectAll() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        _uiState.value = state.copy(selectedIds = state.entries.map { it.id }.toSet())
    }

    fun clearSelection() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        _uiState.value = state.copy(selectedIds = emptySet())
    }

    fun restoreOne(entryId: String) {
        restoreBatch(setOf(entryId))
    }

    fun restoreSelected() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        if (state.selectedIds.isEmpty()) return
        restoreBatch(state.selectedIds)
    }

    private fun restoreBatch(ids: Set<String>) {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        _uiState.value = state.copy(isBusy = true, statusMessage = null)
        viewModelScope.launch {
            try {
                var restoredCount = 0
                var renamedCount = 0
                var missingCount = 0
                val updated = withContext(dispatchers.io) {
                    for (id in ids) {
                        when (val result = trashManager.restore(id)) {
                            is TrashRestoreResult.Restored -> {
                                restoredCount++
                                if (result.renamedDueToCollision) renamedCount++
                            }
                            is TrashRestoreResult.MissingPayload -> missingCount++
                            is TrashRestoreResult.NotFound -> Unit
                        }
                    }
                    trashManager.listEntries()
                }
                val message = buildString {
                    append("Restored $restoredCount item(s)")
                    if (renamedCount > 0) append(" ($renamedCount renamed to avoid overwrite)")
                    if (missingCount > 0) append("; $missingCount missing")
                }
                _uiState.value = TrashUiState.Loaded(
                    entries = updated,
                    totalSizeBytes = updated.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                    selectedIds = emptySet(),
                    statusMessage = message,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                reloadWithMessage("Restore failed: ${ex.message ?: "I/O error"}")
            } catch (ex: SecurityException) {
                reloadWithMessage("Restore denied: ${ex.message ?: "permission denied"}")
            }
        }
    }

    fun requestPermanentDeleteSelected() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        if (state.selectedIds.isEmpty()) return
        _uiState.value = state.copy(pendingPermanentDeleteIds = state.selectedIds)
    }

    fun dismissPermanentDeleteDialog() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        _uiState.value = state.copy(pendingPermanentDeleteIds = null)
    }

    fun confirmPermanentDelete() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        val ids = state.pendingPermanentDeleteIds ?: return
        _uiState.value = state.copy(pendingPermanentDeleteIds = null, isBusy = true)
        viewModelScope.launch {
            try {
                val (result, updated) = withContext(dispatchers.io) {
                    val purge = trashManager.permanentlyDelete(ids)
                    purge to trashManager.listEntries()
                }
                _uiState.value = TrashUiState.Loaded(
                    entries = updated,
                    totalSizeBytes = updated.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                    selectedIds = emptySet(),
                    statusMessage = "Permanently deleted ${result.purgedCount} item(s) (${ByteFormatter.formatDecimal(result.freedBytes)})",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                reloadWithMessage("Delete failed: ${ex.message ?: "I/O error"}")
            } catch (ex: SecurityException) {
                reloadWithMessage("Delete denied: ${ex.message ?: "permission denied"}")
            }
        }
    }

    fun requestEmptyTrash() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        if (state.entries.isEmpty()) return
        _uiState.value = state.copy(showEmptyTrashDialog = true)
    }

    fun dismissEmptyTrashDialog() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        _uiState.value = state.copy(showEmptyTrashDialog = false)
    }

    fun confirmEmptyTrash() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        _uiState.value = state.copy(showEmptyTrashDialog = false, isBusy = true)
        viewModelScope.launch {
            try {
                val (result, updated) = withContext(dispatchers.io) {
                    val purge = trashManager.emptyTrash()
                    purge to trashManager.listEntries()
                }
                _uiState.value = TrashUiState.Loaded(
                    entries = updated,
                    totalSizeBytes = updated.sumOf { it.sizeBytes.coerceAtLeast(0L) },
                    selectedIds = emptySet(),
                    statusMessage = "Emptied Trash (${result.purgedCount} item(s), ${ByteFormatter.formatDecimal(result.freedBytes)})",
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                reloadWithMessage("Empty Trash failed: ${ex.message ?: "I/O error"}")
            } catch (ex: SecurityException) {
                reloadWithMessage("Empty Trash denied: ${ex.message ?: "permission denied"}")
            }
        }
    }

    fun clearStatusMessage() {
        val state = _uiState.value as? TrashUiState.Loaded ?: return
        _uiState.value = state.copy(statusMessage = null)
    }

    private suspend fun reloadWithMessage(message: String) {
        val entries = withContext(dispatchers.io) { runCatching { trashManager.listEntries() }.getOrDefault(emptyList()) }
        _uiState.value = TrashUiState.Loaded(
            entries = entries,
            totalSizeBytes = entries.sumOf { it.sizeBytes.coerceAtLeast(0L) },
            statusMessage = message,
        )
    }

    class Factory(
        private val trashManager: TrashManager,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TrashViewModel(trashManager, dispatchers) as T
        }
    }
}
