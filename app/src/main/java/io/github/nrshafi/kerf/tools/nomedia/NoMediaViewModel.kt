package io.github.nrshafi.kerf.tools.nomedia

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NoMediaViewModel(
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
    private val isPathExcluded: (Path) -> Boolean,
    private val isPathProtectedForDeletion: (Path) -> Boolean,
) : ViewModel() {

    private val engine = NoMediaEngine(
        isPathExcluded = isPathExcluded,
        isPathProtectedForDeletion = isPathProtectedForDeletion,
    )
    private val _uiState = MutableStateFlow<NoMediaUiState>(NoMediaUiState.NeedsPermission)
    val uiState: StateFlow<NoMediaUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var hasScannedOnce = false

    init {
        onResumeCheckPermission()
    }

    fun onResumeCheckPermission() {
        val granted = StoragePermissionHelper.hasAllFilesAccess()
        if (!granted) {
            scanJob?.cancel()
            _uiState.value = NoMediaUiState.NeedsPermission
        } else if (!hasScannedOnce || _uiState.value is NoMediaUiState.NeedsPermission) {
            startScan()
        }
    }

    fun startScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = NoMediaUiState.NeedsPermission
            return
        }
        hasScannedOnce = true
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.value = NoMediaUiState.Scanning(scannedDirs = 0)
            try {
                val root = Environment.getExternalStorageDirectory().toPath()
                val entries = withContext(dispatchers.io) {
                    engine.scan(root) { dirs ->
                        _uiState.value = NoMediaUiState.Scanning(dirs)
                    }
                }
                val prev = _uiState.value as? NoMediaUiState.Ready
                _uiState.value = NoMediaUiState.Ready(
                    entries = entries,
                    filter = prev?.filter ?: NoMediaFilter.ALL,
                    searchQuery = prev?.searchQuery.orEmpty(),
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: IOException) {
                _uiState.value = NoMediaUiState.Error(ex.message ?: "Unable to scan folders")
            } catch (ex: SecurityException) {
                _uiState.value = NoMediaUiState.Error(ex.message ?: "Storage access denied")
            }
        }
    }

    fun setFilter(filter: NoMediaFilter) {
        val current = _uiState.value as? NoMediaUiState.Ready ?: return
        _uiState.value = current.copy(filter = filter)
    }

    fun setSearchQuery(query: String) {
        val current = _uiState.value as? NoMediaUiState.Ready ?: return
        _uiState.value = current.copy(searchQuery = query)
    }

    fun toggleFolder(folderPath: String, hide: Boolean) {
        val current = _uiState.value as? NoMediaUiState.Ready ?: return
        viewModelScope.launch {
            val root = Environment.getExternalStorageDirectory().toPath()
            val target = Paths.get(folderPath)
            val result = withContext(dispatchers.io) {
                engine.setHidden(target, root, hide)
            }
            when (result) {
                is NoMediaToggleResult.Success -> {
                    withContext(dispatchers.io) {
                        mediaScanHelper.scanPaths(listOf(folderPath))
                    }
                    val updated = current.entries.map { entry ->
                        if (entry.folderPath == folderPath) {
                            entry.copy(hasNoMedia = result.nowHidden)
                        } else {
                            entry
                        }
                    }
                    _uiState.value = current.copy(
                        entries = NoMediaEngine.sortEntries(updated),
                        statusMessage = if (result.nowHidden) {
                            "Hidden from Gallery (.nomedia created)"
                        } else {
                            "Visible to Gallery (.nomedia removed)"
                        },
                    )
                }
                is NoMediaToggleResult.Rejected -> {
                    _uiState.value = current.copy(statusMessage = result.reason)
                }
                is NoMediaToggleResult.Error -> {
                    _uiState.value = current.copy(statusMessage = result.message)
                }
            }
        }
    }

    fun hidePickedTreeUri(treeUriString: String) {
        val current = _uiState.value as? NoMediaUiState.Ready ?: return
        val root = Environment.getExternalStorageDirectory().toPath()
        val resolved = SafTreePathResolver.resolvePrimaryExternalTreePath(treeUriString, root)
        if (resolved == null) {
            _uiState.value = current.copy(statusMessage = "Choose a subfolder in internal storage")
            return
        }
        viewModelScope.launch {
            val folder = Paths.get(resolved)
            val result = withContext(dispatchers.io) {
                val toggle = engine.setHidden(folder, root, hide = true)
                val refreshed = if (toggle is NoMediaToggleResult.Success) {
                    mediaScanHelper.scanPaths(listOf(resolved))
                    engine.inspectDirectory(folder, root)
                } else {
                    null
                }
                toggle to refreshed
            }
            val (toggle, refreshed) = result
            when (toggle) {
                is NoMediaToggleResult.Success -> {
                    val filtered = current.entries.filterNot { it.folderPath == resolved }
                    val merged = if (refreshed != null) filtered + refreshed else filtered
                    _uiState.value = current.copy(
                        entries = NoMediaEngine.sortEntries(merged),
                        statusMessage = "Added .nomedia in ${refreshed?.displayPath ?: resolved}",
                    )
                }
                is NoMediaToggleResult.Rejected -> {
                    _uiState.value = current.copy(statusMessage = toggle.reason)
                }
                is NoMediaToggleResult.Error -> {
                    _uiState.value = current.copy(statusMessage = toggle.message)
                }
            }
        }
    }

    fun clearStatusMessage() {
        val current = _uiState.value as? NoMediaUiState.Ready ?: return
        _uiState.value = current.copy(statusMessage = null)
    }

    class Factory(
        private val mediaScanHelper: MediaScanHelper,
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (Path) -> Boolean,
        private val isPathProtectedForDeletion: (Path) -> Boolean,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NoMediaViewModel(
                mediaScanHelper = mediaScanHelper,
                dispatchers = dispatchers,
                isPathExcluded = isPathExcluded,
                isPathProtectedForDeletion = isPathProtectedForDeletion,
            ) as T
        }
    }
}
