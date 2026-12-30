package io.github.nrshafi.kerf.tools.folderdiff

import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.SafTreePathResolver
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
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

class FolderDiffViewModel(
    private val dispatchers: CoroutineDispatchers,
    private val isPathExcluded: (Path) -> Boolean,
) : ViewModel() {

    private val engine = FolderDiffEngine(isPathExcluded = isPathExcluded)
    private val _uiState = MutableStateFlow(FolderDiffUiState())
    val uiState: StateFlow<FolderDiffUiState> = _uiState.asStateFlow()

    init {
        onResumeCheckPermission()
    }

    fun onResumeCheckPermission() {
        val granted = StoragePermissionHelper.hasAllFilesAccess()
        _uiState.update { state ->
            val root = Environment.getExternalStorageDirectory().toPath()
            state.copy(
                hasAllFilesAccess = granted,
                leftPath = state.leftPath.ifBlank { root.resolve("Download").toString() },
                rightPath = state.rightPath.ifBlank { root.resolve("Documents").toString() },
            )
        }
    }

    fun setLeftPreset(relativeFolder: String) {
        val root = Environment.getExternalStorageDirectory().toPath()
        _uiState.update { it.copy(leftPath = root.resolve(relativeFolder).toString(), errorMessage = null) }
    }

    fun setRightPreset(relativeFolder: String) {
        val root = Environment.getExternalStorageDirectory().toPath()
        _uiState.update { it.copy(rightPath = root.resolve(relativeFolder).toString(), errorMessage = null) }
    }

    fun setLeftTreeUri(uriString: String) {
        val root = Environment.getExternalStorageDirectory().toPath()
        val resolved = SafTreePathResolver.resolvePrimaryExternalTreePath(uriString, root)
        if (resolved == null) {
            _uiState.update { it.copy(statusMessage = "Pick a subfolder inside internal storage") }
        } else {
            _uiState.update { it.copy(leftPath = resolved, errorMessage = null) }
        }
    }

    fun setRightTreeUri(uriString: String) {
        val root = Environment.getExternalStorageDirectory().toPath()
        val resolved = SafTreePathResolver.resolvePrimaryExternalTreePath(uriString, root)
        if (resolved == null) {
            _uiState.update { it.copy(statusMessage = "Pick a subfolder inside internal storage") }
        } else {
            _uiState.update { it.copy(rightPath = resolved, errorMessage = null) }
        }
    }

    fun swapFolders() {
        _uiState.update { state ->
            state.copy(leftPath = state.rightPath, rightPath = state.leftPath, errorMessage = null)
        }
    }

    fun setMode(mode: FolderDiffMode) {
        _uiState.update { it.copy(mode = mode) }
    }

    fun setActiveTab(tab: FolderDiffFilterTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun compare() {
        val current = _uiState.value
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.update { it.copy(hasAllFilesAccess = false) }
            return
        }
        val left = current.leftPath.trim()
        val right = current.rightPath.trim()
        if (left.isEmpty() || right.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Select both left and right folders") }
            return
        }
        _uiState.update { it.copy(isComparing = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val summary = withContext(dispatchers.io) {
                    engine.compare(Paths.get(left), Paths.get(right), current.mode)
                }
                _uiState.update {
                    it.copy(
                        isComparing = false,
                        summary = summary,
                        activeTab = FolderDiffFilterTab.CHANGES,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: IllegalArgumentException) {
                _uiState.update { it.copy(isComparing = false, errorMessage = ex.message) }
            } catch (ex: IOException) {
                _uiState.update { it.copy(isComparing = false, errorMessage = ex.message ?: "Unable to compare folders") }
            } catch (ex: SecurityException) {
                _uiState.update { it.copy(isComparing = false, errorMessage = ex.message ?: "Storage access denied") }
            }
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (Path) -> Boolean,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FolderDiffViewModel(
                dispatchers = dispatchers,
                isPathExcluded = isPathExcluded,
            ) as T
        }
    }
}
