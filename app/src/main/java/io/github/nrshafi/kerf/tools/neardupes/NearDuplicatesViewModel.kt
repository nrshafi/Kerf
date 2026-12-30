package io.github.nrshafi.kerf.tools.neardupes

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

class NearDuplicatesViewModel(
    private val trashManager: TrashManager,
    private val dispatchers: CoroutineDispatchers,
    private val isPathExcluded: (Path) -> Boolean,
) : ViewModel() {

    private val scanner = NearDuplicateScanner(isPathExcluded = isPathExcluded)
    private val _uiState = MutableStateFlow<NearDuplicatesUiState>(NearDuplicatesUiState.NeedsPermission)
    val uiState: StateFlow<NearDuplicatesUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var hasScannedOnce = false
    private var currentPreset: NearDupeFolderPreset = NearDupeFolderPreset.ALL_PHOTOS
    private var currentSensitivity: SimilaritySensitivity = SimilaritySensitivity.BALANCED

    init {
        onResumeCheckPermission()
    }

    fun onResumeCheckPermission() {
        val granted = StoragePermissionHelper.hasAllFilesAccess()
        if (!granted) {
            scanJob?.cancel()
            _uiState.value = NearDuplicatesUiState.NeedsPermission
        } else if (!hasScannedOnce || _uiState.value is NearDuplicatesUiState.NeedsPermission) {
            startScan()
        }
    }

    fun setPreset(preset: NearDupeFolderPreset) {
        if (currentPreset == preset && _uiState.value is NearDuplicatesUiState.Ready) return
        currentPreset = preset
        startScan()
    }

    fun setSensitivity(sensitivity: SimilaritySensitivity) {
        currentSensitivity = sensitivity
        val current = _uiState.value as? NearDuplicatesUiState.Ready ?: return
        viewModelScope.launch {
            val regrouped = withContext(dispatchers.default) {
                DHashEngine.groupBySimilarity(current.allHashedPhotos, sensitivity.maxHamming)
            }
            _uiState.value = current.copy(
                sensitivity = sensitivity,
                groups = regrouped,
                selectedPaths = emptySet(),
            )
        }
    }

    fun startScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = NearDuplicatesUiState.NeedsPermission
            return
        }
        hasScannedOnce = true
        scanJob?.cancel()
        val preset = currentPreset
        val sensitivity = currentSensitivity
        scanJob = viewModelScope.launch {
            _uiState.value = NearDuplicatesUiState.Scanning(0, 0)
            try {
                val externalRoot = Environment.getExternalStorageDirectory().toPath()
                val roots = preset.relativePaths.map { externalRoot.resolve(it) }
                val output = withContext(dispatchers.io) {
                    scanner.scan(externalRoot, roots) { hashed, total ->
                        _uiState.value = NearDuplicatesUiState.Scanning(hashed, total)
                    }
                }
                val groups = withContext(dispatchers.default) {
                    DHashEngine.groupBySimilarity(output.photos, sensitivity.maxHamming)
                }
                _uiState.value = NearDuplicatesUiState.Ready(
                    preset = preset,
                    sensitivity = sensitivity,
                    allHashedPhotos = output.photos,
                    groups = groups,
                    truncated = output.truncated,
                    skippedSymlinks = output.skippedSymlinks,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: IOException) {
                _uiState.value = NearDuplicatesUiState.Error(ex.message ?: "Unable to scan photos")
            } catch (ex: SecurityException) {
                _uiState.value = NearDuplicatesUiState.Error(ex.message ?: "Storage access denied")
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        _uiState.value = NearDuplicatesUiState.Ready(
            preset = currentPreset,
            sensitivity = currentSensitivity,
            allHashedPhotos = emptyList(),
            groups = emptyList(),
            statusMessage = "Scan cancelled",
        )
    }

    fun togglePhoto(path: String) {
        val current = _uiState.value as? NearDuplicatesUiState.Ready ?: return
        val updated = NearDuplicateSelectionGuard.toggle(current.groups, current.selectedPaths, path)
        _uiState.value = current.copy(selectedPaths = updated)
    }

    fun selectKeepBest() {
        val current = _uiState.value as? NearDuplicatesUiState.Ready ?: return
        _uiState.value = current.copy(selectedPaths = NearDuplicateSelectionGuard.selectKeepBest(current.groups))
    }

    fun selectKeepNewest() {
        val current = _uiState.value as? NearDuplicatesUiState.Ready ?: return
        _uiState.value = current.copy(selectedPaths = NearDuplicateSelectionGuard.selectKeepNewest(current.groups))
    }

    fun clearSelection() {
        val current = _uiState.value as? NearDuplicatesUiState.Ready ?: return
        _uiState.value = current.copy(selectedPaths = emptySet())
    }

    fun requestMoveToTrash() {
        val current = _uiState.value as? NearDuplicatesUiState.Ready ?: return
        val safe = NearDuplicateSelectionGuard.sanitizeForDeletion(current.groups, current.selectedPaths)
        if (safe.isEmpty()) return
        _uiState.value = current.copy(selectedPaths = safe, showConfirmDialog = true)
    }

    fun dismissConfirmDialog() {
        val current = _uiState.value as? NearDuplicatesUiState.Ready ?: return
        _uiState.value = current.copy(showConfirmDialog = false)
    }

    fun confirmMoveToTrash() {
        val current = _uiState.value as? NearDuplicatesUiState.Ready ?: return
        val targets = NearDuplicateSelectionGuard.sanitizeForDeletion(current.groups, current.selectedPaths).toList()
        if (targets.isEmpty()) {
            _uiState.value = current.copy(showConfirmDialog = false)
            return
        }
        _uiState.value = current.copy(showConfirmDialog = false, isMoving = true)
        viewModelScope.launch {
            val movedPaths = mutableSetOf<String>()
            var skipped = 0
            withContext(dispatchers.io) {
                for (rawPath in targets) {
                    if (trashManager.moveToTrash(Paths.get(rawPath)) is TrashMoveResult.Moved) {
                        movedPaths.add(rawPath)
                    } else {
                        skipped++
                    }
                }
            }
            val remainingPhotos = current.allHashedPhotos.filter { it.path !in movedPaths }
            val regrouped = withContext(dispatchers.default) {
                DHashEngine.groupBySimilarity(remainingPhotos, current.sensitivity.maxHamming)
            }
            val msg = buildString {
                append("Moved ${movedPaths.size} photo")
                if (movedPaths.size != 1) append("s")
                append(" to Trash")
                if (skipped > 0) append(" ($skipped skipped)")
            }
            _uiState.value = current.copy(
                allHashedPhotos = remainingPhotos,
                groups = regrouped,
                selectedPaths = emptySet(),
                isMoving = false,
                statusMessage = msg,
            )
        }
    }

    fun clearStatusMessage() {
        val current = _uiState.value as? NearDuplicatesUiState.Ready ?: return
        _uiState.value = current.copy(statusMessage = null)
    }

    class Factory(
        private val trashManager: TrashManager,
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (Path) -> Boolean,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NearDuplicatesViewModel(
                trashManager = trashManager,
                dispatchers = dispatchers,
                isPathExcluded = isPathExcluded,
            ) as T
        }
    }
}
