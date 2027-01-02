package io.github.nrshafi.kerf.tools.treemap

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

class TreemapViewModel(
    private val scanner: StorageScanner,
    private val trashManager: TrashManager,
    private val dispatchers: CoroutineDispatchers,
    private val isPathProtectedForDeletion: (java.nio.file.Path) -> Boolean = { false },
    private val initialFolderPath: String? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow<TreemapUiState>(TreemapUiState.Idle)
    val uiState: StateFlow<TreemapUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null

    init {
        checkPermissionAndScan()
    }

    fun onResumeCheckPermission() {
        val current = _uiState.value
        if (current is TreemapUiState.NeedsPermission && StoragePermissionHelper.hasAllFilesAccess()) {
            startScan()
        }
    }

    fun checkPermissionAndScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = TreemapUiState.NeedsPermission
            return
        }
        startScan()
    }

    fun startScan() {
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = TreemapUiState.NeedsPermission
            return
        }
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.value = TreemapUiState.Scanning(
                ScanProgress(scannedFiles = 0, scannedBytes = 0L, currentDirName = "Internal", skippedCount = 0),
            )
            try {
                val rootPath = Environment.getExternalStorageDirectory().toPath()
                val result = withContext(dispatchers.io) {
                    scanner.scan(rootPath) { progress ->
                        _uiState.value = TreemapUiState.Scanning(progress)
                    }
                }
                val (targetNode, breadcrumbs) = resolveInitialTarget(result.root, initialFolderPath)
                val (rects, breakdown, largest) = withContext(dispatchers.default) {
                    Triple(
                        SquarifiedTreemapLayout.layout(targetNode.children),
                        StorageInsights.categoryBreakdown(targetNode),
                        StorageInsights.topLargestFiles(targetNode),
                    )
                }
                _uiState.value = TreemapUiState.Loaded(
                    root = result.root,
                    breadcrumbPaths = breadcrumbs,
                    currentNode = targetNode,
                    rects = rects,
                    skippedCount = result.skippedCount,
                    categoryBreakdown = breakdown,
                    largestFiles = largest,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: SecurityException) {
                _uiState.value = TreemapUiState.Error("Storage permission denied: ${ex.message ?: "check All files access"}")
            } catch (ex: IOException) {
                _uiState.value = TreemapUiState.Error("Failed to scan storage: ${ex.message ?: "I/O error"}")
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        if (_uiState.value is TreemapUiState.Scanning) {
            _uiState.value = TreemapUiState.Idle
        }
    }

    fun setActiveTab(tab: TreemapViewTab) {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        _uiState.value = state.copy(activeTab = tab)
    }

    fun setSortOrder(order: TreemapSortOrder) {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        _uiState.value = state.copy(sortOrder = order)
    }

    fun setSearchQuery(query: String) {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        _uiState.value = state.copy(searchQuery = query)
    }

    fun drillInto(node: StorageNode) {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        if (!node.isDirectory || node.isSyntheticOther) return
        val resolved = StorageScanner.findNodeByPath(state.root, node.path) ?: return
        viewModelScope.launch {
            val (rects, breakdown, largest) = withContext(dispatchers.default) {
                Triple(
                    SquarifiedTreemapLayout.layout(resolved.children),
                    StorageInsights.categoryBreakdown(resolved),
                    StorageInsights.topLargestFiles(resolved),
                )
            }
            val nextBreadcrumbs = if (state.breadcrumbPaths.lastOrNull() == resolved.path) {
                state.breadcrumbPaths
            } else {
                state.breadcrumbPaths + resolved.path
            }
            _uiState.value = state.copy(
                breadcrumbPaths = nextBreadcrumbs,
                currentNode = resolved,
                rects = rects,
                categoryBreakdown = breakdown,
                largestFiles = largest,
                selectedFile = null,
                statusMessage = null,
            )
        }
    }

    fun jumpToBreadcrumb(path: String) {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        val idx = state.breadcrumbPaths.indexOf(path)
        if (idx == -1) return
        val target = StorageScanner.findNodeByPath(state.root, path) ?: return
        viewModelScope.launch {
            val (rects, breakdown, largest) = withContext(dispatchers.default) {
                Triple(
                    SquarifiedTreemapLayout.layout(target.children),
                    StorageInsights.categoryBreakdown(target),
                    StorageInsights.topLargestFiles(target),
                )
            }
            _uiState.value = state.copy(
                breadcrumbPaths = state.breadcrumbPaths.take(idx + 1),
                currentNode = target,
                rects = rects,
                categoryBreakdown = breakdown,
                largestFiles = largest,
                selectedFile = null,
                statusMessage = null,
            )
        }
    }

    fun selectFile(node: StorageNode) {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        if (node.isSyntheticOther) return
        _uiState.value = state.copy(selectedFile = node, statusMessage = null)
    }

    fun dismissFileDetail() {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        _uiState.value = state.copy(selectedFile = null)
    }

    fun requestDelete(node: StorageNode) {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        if (node.isSyntheticOther || node.path == state.root.path) return
        val protected = try {
            isPathProtectedForDeletion(Paths.get(node.path))
        } catch (_: Exception) {
            false
        }
        if (protected) {
            _uiState.value = state.copy(
                selectedFile = null,
                statusMessage = "Protected by Excluded folders",
            )
            return
        }
        _uiState.value = state.copy(selectedFile = null, pendingDeleteNode = node)
    }

    fun dismissDeleteDialog() {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        _uiState.value = state.copy(pendingDeleteNode = null)
    }

    fun confirmDelete() {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        val target = state.pendingDeleteNode ?: return
        _uiState.value = state.copy(pendingDeleteNode = null)

        viewModelScope.launch {
            try {
                val moveResult = withContext(dispatchers.io) {
                    trashManager.moveToTrash(Paths.get(target.path))
                }
                when (moveResult) {
                    is TrashMoveResult.Moved -> {
                        val updatedRoot = withContext(dispatchers.default) {
                            StorageScanner.pruneNode(state.root, target.path)
                        }
                        val safeBreadcrumbs = state.breadcrumbPaths.filter {
                            StorageScanner.findNodeByPath(updatedRoot, it) != null
                        }.ifEmpty { listOf(updatedRoot.path) }
                        val updatedCurrent = StorageScanner.findNodeByPath(updatedRoot, safeBreadcrumbs.last())
                            ?: updatedRoot
                        val (updatedRects, updatedBreakdown, updatedLargest) = withContext(dispatchers.default) {
                            Triple(
                                SquarifiedTreemapLayout.layout(updatedCurrent.children),
                                StorageInsights.categoryBreakdown(updatedCurrent),
                                StorageInsights.topLargestFiles(updatedCurrent),
                            )
                        }
                        _uiState.value = state.copy(
                            root = updatedRoot,
                            breadcrumbPaths = safeBreadcrumbs,
                            currentNode = updatedCurrent,
                            rects = updatedRects,
                            categoryBreakdown = updatedBreakdown,
                            largestFiles = updatedLargest,
                            statusMessage = "Moved ${target.name} to Trash (${ByteFormatter.formatDecimal(moveResult.entry.sizeBytes)})",
                        )
                    }
                    is TrashMoveResult.SkippedSymlink -> {
                        _uiState.value = state.copy(statusMessage = "Skipped symbolic link: ${target.name}")
                    }
                    is TrashMoveResult.Rejected -> {
                        _uiState.value = state.copy(statusMessage = "Could not move to Trash: ${moveResult.reason}")
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                _uiState.value = state.copy(statusMessage = "Move to Trash failed: ${ex.message ?: "I/O error"}")
            } catch (ex: SecurityException) {
                _uiState.value = state.copy(statusMessage = "Move to Trash denied: ${ex.message ?: "permission denied"}")
            }
        }
    }

    fun clearStatusMessage() {
        val state = _uiState.value as? TreemapUiState.Loaded ?: return
        _uiState.value = state.copy(statusMessage = null)
    }

    private fun resolveInitialTarget(root: StorageNode, rawTarget: String?): Pair<StorageNode, List<String>> {
        if (rawTarget.isNullOrBlank()) return root to listOf(root.path)
        val rootClean = root.path.trimEnd('/')
        var candidate = rawTarget.trim().trimEnd('/')
        while (candidate.startsWith(rootClean) && candidate.length > rootClean.length) {
            val found = StorageScanner.findNodeByPath(root, candidate)
            if (found != null && found.isDirectory && !found.isSyntheticOther) {
                val chain = mutableListOf(root.path)
                val relative = found.path.removePrefix(rootClean).trim('/')
                if (relative.isNotEmpty()) {
                    var accum = rootClean
                    for (segment in relative.split('/')) {
                        accum = "$accum/$segment"
                        chain += accum
                    }
                }
                return found to chain
            }
            candidate = candidate.substringBeforeLast('/', "")
        }
        return root to listOf(root.path)
    }

    override fun onCleared() {
        scanJob?.cancel()
    }

    class Factory(
        private val trashManager: TrashManager,
        private val dispatchers: CoroutineDispatchers,
        private val isPathProtectedForDeletion: (java.nio.file.Path) -> Boolean = { false },
        private val initialFolderPath: String? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TreemapViewModel(
                scanner = StorageScanner(),
                trashManager = trashManager,
                dispatchers = dispatchers,
                isPathProtectedForDeletion = isPathProtectedForDeletion,
                initialFolderPath = initialFolderPath,
            ) as T
        }
    }
}
