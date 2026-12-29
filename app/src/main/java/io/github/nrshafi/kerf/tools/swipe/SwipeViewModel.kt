package io.github.nrshafi.kerf.tools.swipe

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Environment
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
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

class SwipeViewModel(
    private val scanner: SwipePhotoScanner,
    private val trashManager: TrashManager,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow<SwipeUiState>(SwipeUiState.Loading(SwipePhotoPreset.CAMERA.label))
    val uiState: StateFlow<SwipeUiState> = _uiState.asStateFlow()

    private val previewCache = LinkedHashMap<String, ImageBitmap>(MAX_PREVIEW_CACHE, 0.75f, true)
    private var scanJob: Job? = null
    private var previewJob: Job? = null
    private var activePreset: SwipePhotoPreset = SwipePhotoPreset.CAMERA
    private var activeCustomPath: String = ""

    init {
        loadPreset(SwipePhotoPreset.CAMERA)
    }

    fun onResumeCheckPermission() {
        val current = _uiState.value
        if (current is SwipeUiState.NeedsPermission && StoragePermissionHelper.hasAllFilesAccess()) {
            loadPreset(activePreset, activeCustomPath)
        }
    }

    fun rescan() {
        loadPreset(activePreset, activeCustomPath)
    }

    fun selectPreset(preset: SwipePhotoPreset) {
        if (preset == SwipePhotoPreset.CUSTOM) {
            val current = _uiState.value
            if (current is SwipeUiState.Reviewing) {
                _uiState.value = current.copy(showCustomFolderDialog = true)
            } else {
                loadPreset(SwipePhotoPreset.CUSTOM, activeCustomPath)
            }
            return
        }
        loadPreset(preset, activeCustomPath)
    }

    fun dismissCustomFolderDialog() {
        val current = _uiState.value as? SwipeUiState.Reviewing ?: return
        _uiState.value = current.copy(showCustomFolderDialog = false)
    }

    fun applyCustomFolder(folderPath: String) {
        val cleaned = folderPath.trim()
        if (cleaned.isEmpty()) return
        loadPreset(SwipePhotoPreset.CUSTOM, cleaned)
    }

    private fun loadPreset(preset: SwipePhotoPreset, customPath: String = activeCustomPath) {
        activePreset = preset
        activeCustomPath = customPath
        if (!StoragePermissionHelper.hasAllFilesAccess()) {
            _uiState.value = SwipeUiState.NeedsPermission
            return
        }
        scanJob?.cancel()
        previewJob?.cancel()
        previewCache.clear()
        _uiState.value = SwipeUiState.Loading(preset.label)
        scanJob = viewModelScope.launch {
            try {
                val root = Environment.getExternalStorageDirectory().toPath()
                val items = withContext(dispatchers.io) {
                    scanner.scan(root, preset, customPath)
                }
                val session = SwipeSessionState(items = items)
                val initialState = SwipeUiState.Reviewing(
                    preset = preset,
                    customFolderPath = customPath,
                    session = session,
                    showSummary = false,
                )
                _uiState.value = initialState
                session.currentItem?.let { loadPreviewFor(it.path) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                _uiState.value = SwipeUiState.Error("Failed to scan photos: ${ex.message ?: "I/O error"}")
            } catch (ex: SecurityException) {
                _uiState.value = SwipeUiState.Error("Permission denied: ${ex.message ?: "check All files access"}")
            }
        }
    }

    fun swipeLeftTrash() {
        val current = _uiState.value as? SwipeUiState.Reviewing ?: return
        if (current.session.isFinished || current.isCommitting) return
        val nextSession = current.session.markTrash()
        applySessionUpdate(current, nextSession)
    }

    fun swipeRightKeep() {
        val current = _uiState.value as? SwipeUiState.Reviewing ?: return
        if (current.session.isFinished || current.isCommitting) return
        val nextSession = current.session.markKeep()
        applySessionUpdate(current, nextSession)
    }

    fun undoLast() {
        val current = _uiState.value as? SwipeUiState.Reviewing ?: return
        if (!current.session.canUndo || current.isCommitting) return
        val nextSession = current.session.undo()
        _uiState.value = current.copy(
            session = nextSession,
            showSummary = false,
            currentPreview = nextSession.currentItem?.let { previewCache[it.path] },
            statusMessage = null,
        )
        nextSession.currentItem?.let { loadPreviewFor(it.path) }
    }

    fun openSummary() {
        val current = _uiState.value as? SwipeUiState.Reviewing ?: return
        _uiState.value = current.copy(showSummary = true)
    }

    fun closeSummary() {
        val current = _uiState.value as? SwipeUiState.Reviewing ?: return
        _uiState.value = current.copy(showSummary = false)
    }

    fun unmarkFromSummary(path: String) {
        val current = _uiState.value as? SwipeUiState.Reviewing ?: return
        _uiState.value = current.copy(session = current.session.unmarkFromSummary(path))
    }

    fun confirmMoveStagedToTrash() {
        val current = _uiState.value as? SwipeUiState.Reviewing ?: return
        val staged = current.session.markedForTrash
        if (staged.isEmpty() || current.isCommitting) return
        _uiState.value = current.copy(isCommitting = true, statusMessage = null)
        viewModelScope.launch {
            try {
                val movedPaths = LinkedHashSet<String>()
                var movedBytes = 0L
                var skippedCount = 0
                withContext(dispatchers.io) {
                    for (item in staged) {
                        when (val res = trashManager.moveToTrash(Paths.get(item.path))) {
                            is TrashMoveResult.Moved -> {
                                movedPaths.add(item.path)
                                movedBytes += res.entry.sizeBytes
                            }
                            is TrashMoveResult.SkippedSymlink,
                            is TrashMoveResult.Rejected,
                            -> skippedCount++
                        }
                    }
                }
                val remainingItems = current.session.items.filterNot { it.path in movedPaths }
                val newSession = SwipeSessionState(
                    items = remainingItems,
                    currentIndex = 0,
                    markedForTrash = emptyList(),
                    keptCount = 0,
                    history = emptyList(),
                )
                val msg = buildString {
                    append("Moved ${movedPaths.size} photo(s) to Trash (${ByteFormatter.formatDecimal(movedBytes)})")
                    if (skippedCount > 0) append("; skipped $skippedCount")
                }
                _uiState.value = current.copy(
                    session = newSession,
                    currentPreview = newSession.currentItem?.let { previewCache[it.path] },
                    showSummary = false,
                    isCommitting = false,
                    statusMessage = msg,
                )
                newSession.currentItem?.let { loadPreviewFor(it.path) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (ex: IOException) {
                _uiState.value = current.copy(
                    isCommitting = false,
                    statusMessage = "Move to Trash failed: ${ex.message ?: "I/O error"}",
                )
            } catch (ex: SecurityException) {
                _uiState.value = current.copy(
                    isCommitting = false,
                    statusMessage = "Move to Trash denied: ${ex.message ?: "permission denied"}",
                )
            }
        }
    }

    fun clearStatusMessage() {
        val current = _uiState.value as? SwipeUiState.Reviewing ?: return
        _uiState.value = current.copy(statusMessage = null)
    }

    private fun applySessionUpdate(current: SwipeUiState.Reviewing, nextSession: SwipeSessionState) {
        val autoOpenSummary = nextSession.isFinished && nextSession.markedForTrash.isNotEmpty()
        _uiState.value = current.copy(
            session = nextSession,
            currentPreview = nextSession.currentItem?.let { previewCache[it.path] },
            showSummary = autoOpenSummary,
            statusMessage = null,
        )
        nextSession.currentItem?.let { loadPreviewFor(it.path) }
    }

    private fun loadPreviewFor(path: String) {
        previewCache[path]?.let { cached ->
            val current = _uiState.value as? SwipeUiState.Reviewing
            if (current != null && current.session.currentItem?.path == path) {
                _uiState.value = current.copy(currentPreview = cached)
            }
            return
        }
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            val decoded = withContext(dispatchers.io) { decodeSampledPreview(path) } ?: return@launch
            if (previewCache.size >= MAX_PREVIEW_CACHE) {
                val oldestKey = previewCache.entries.firstOrNull()?.key
                if (oldestKey != null) previewCache.remove(oldestKey)
            }
            previewCache[path] = decoded
            val current = _uiState.value as? SwipeUiState.Reviewing
            if (current != null && current.session.currentItem?.path == path) {
                _uiState.value = current.copy(currentPreview = decoded)
            }
        }
    }

    private fun decodeSampledPreview(path: String): ImageBitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return null
            var sampleSize = 1
            val longest = maxOf(width, height)
            while (longest / sampleSize > MAX_PREVIEW_EDGE_PX) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val raw = BitmapFactory.decodeFile(path, opts) ?: return null
            val rotated = rotateByExif(path, raw)
            rotated.asImageBitmap()
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun rotateByExif(path: String, bitmap: Bitmap): Bitmap {
        val orientation = try {
            ExifInterface(path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } catch (_: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        return try {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        } catch (_: OutOfMemoryError) {
            bitmap
        }
    }

    override fun onCleared() {
        scanJob?.cancel()
        previewJob?.cancel()
    }

    class Factory(
        private val trashManager: TrashManager,
        private val dispatchers: CoroutineDispatchers,
        private val isPathExcluded: (java.nio.file.Path) -> Boolean = { false },
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SwipeViewModel(
                scanner = SwipePhotoScanner(isPathExcluded = isPathExcluded),
                trashManager = trashManager,
                dispatchers = dispatchers,
            ) as T
        }
    }

    private companion object {
        const val MAX_PREVIEW_EDGE_PX = 1080
        const val MAX_PREVIEW_CACHE = 5
    }
}
