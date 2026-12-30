package io.github.nrshafi.kerf.tools.renamer

import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.SafTreePathResolver
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.io.IOException
import java.nio.file.Path
import java.nio.file.Paths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RenamerViewModel(
    undoJournalPath: Path,
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
    private val isPathExcluded: (Path) -> Boolean,
) : ViewModel() {

    private val undoStore = RenameUndoStore(undoJournalPath)
    private val engine = BatchRenameEngine(
        undoStore = undoStore,
        mediaScanHelper = mediaScanHelper,
        isPathExcluded = isPathExcluded,
    )

    private val _uiState = MutableStateFlow(RenamerUiState())
    val uiState: StateFlow<RenamerUiState> = _uiState.asStateFlow()

    init {
        onResumeCheckPermission()
    }

    fun onResumeCheckPermission() {
        val granted = StoragePermissionHelper.hasAllFilesAccess()
        _uiState.update { it.copy(hasAllFilesAccess = granted) }
        viewModelScope.launch {
            val batches = withContext(dispatchers.io) { undoStore.load().batches }
            _uiState.update { it.copy(undoBatches = batches) }
        }
    }

    fun selectFolderPreset(relativePath: String) {
        val root = Environment.getExternalStorageDirectory().toPath()
        val resolved = SafTreePathResolver.resolveUserFolderInput(relativePath, root)
        if (resolved == null) {
            _uiState.update { it.copy(statusMessage = "Invalid folder path") }
            return
        }
        loadFolder(Paths.get(resolved))
    }

    fun selectFolderFromUri(uriString: String) {
        val root = Environment.getExternalStorageDirectory().toPath()
        val resolved = SafTreePathResolver.resolvePrimaryExternalTreePath(uriString, root)
        if (resolved == null) {
            _uiState.update { it.copy(statusMessage = "Pick a folder inside internal storage") }
            return
        }
        loadFolder(Paths.get(resolved))
    }

    fun reloadFolder() {
        val path = _uiState.value.selectedFolderPath
        if (path.isNotBlank()) loadFolder(Paths.get(path))
    }

    private fun loadFolder(folder: Path) {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.update { it.copy(hasAllFilesAccess = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, selectedFolderPath = folder.toString()) }
            val files = withContext(dispatchers.io) {
                try {
                    engine.listFolderFiles(folder)
                } catch (_: IOException) {
                    emptyList()
                }
            }
            val plan = withContext(dispatchers.default) {
                engine.plan(folder, files, _uiState.value.config)
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    sourceFiles = files,
                    plan = plan,
                )
            }
        }
    }

    fun updateConfig(transform: (RenameConfig) -> RenameConfig) {
        val current = _uiState.value
        val updatedConfig = transform(current.config)
        val plan = if (current.selectedFolderPath.isNotBlank()) {
            engine.plan(Paths.get(current.selectedFolderPath), current.sourceFiles, updatedConfig)
        } else {
            RenamePlan()
        }
        _uiState.update { it.copy(config = updatedConfig, plan = plan) }
    }

    fun applyRenames() {
        val current = _uiState.value
        if (!current.plan.canApply || current.selectedFolderPath.isBlank()) return
        val folder = Paths.get(current.selectedFolderPath)
        _uiState.update { it.copy(isApplying = true) }
        viewModelScope.launch {
            val result = withContext(dispatchers.io) {
                engine.execute(folder, current.plan)
            }
            val files = withContext(dispatchers.io) { engine.listFolderFiles(folder) }
            val batches = withContext(dispatchers.io) { undoStore.load().batches }
            val nextPlan = engine.plan(folder, files, _uiState.value.config)
            _uiState.update {
                it.copy(
                    isApplying = false,
                    sourceFiles = files,
                    plan = nextPlan,
                    undoBatches = batches,
                    statusMessage = "Renamed ${result.succeeded} file(s)" +
                        if (result.skipped > 0) " · ${result.skipped} skipped" else "",
                )
            }
        }
    }

    fun openUndoSheet() {
        _uiState.update { it.copy(showUndoSheet = true) }
    }

    fun dismissUndoSheet() {
        _uiState.update { it.copy(showUndoSheet = false) }
    }

    fun undoBatch(record: RenameBatchRecord) {
        viewModelScope.launch {
            val (restored, skipped) = withContext(dispatchers.io) { engine.undoBatch(record) }
            val batches = withContext(dispatchers.io) { undoStore.load().batches }
            val path = _uiState.value.selectedFolderPath
            val files = if (path.isNotBlank()) withContext(dispatchers.io) { engine.listFolderFiles(Paths.get(path)) } else emptyList()
            val plan = if (path.isNotBlank()) engine.plan(Paths.get(path), files, _uiState.value.config) else RenamePlan()
            _uiState.update {
                it.copy(
                    undoBatches = batches,
                    sourceFiles = files,
                    plan = plan,
                    statusMessage = "Restored $restored name(s)" + if (skipped > 0) " · $skipped skipped" else "",
                )
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val undoJournalPath: Path,
        private val mediaScanHelper: MediaScanHelper,
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (Path) -> Boolean,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RenamerViewModel(
                undoJournalPath = undoJournalPath,
                mediaScanHelper = mediaScanHelper,
                dispatchers = dispatchers,
                isPathExcluded = isPathExcluded,
            ) as T
        }
    }
}
