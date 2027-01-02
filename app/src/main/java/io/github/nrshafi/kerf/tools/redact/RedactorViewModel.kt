package io.github.nrshafi.kerf.tools.redact

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RedactorViewModel(
    private val application: Application,
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
    private val initialUri: String? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RedactorUiState())
    val uiState: StateFlow<RedactorUiState> = _uiState.asStateFlow()

    init {
        if (!initialUri.isNullOrBlank()) {
            val resolved = io.github.nrshafi.kerf.core.storage.FileShareHelper
                .resolveReadableUri(application, initialUri)
                .toString()
            loadImage(resolved)
        }
    }

    fun loadImage(uriString: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    selectedUri = uriString,
                    previewBitmap = null,
                    boxes = emptyList(),
                    exportSummary = null,
                    errorMessage = null,
                )
            }
            try {
                val uri = uriString.toUri()
                val name = queryDisplayName(uri) ?: "image.png"
                val bitmap = withContext(dispatchers.io) {
                    ImageRedactorEngine.decodePreview(application.contentResolver, uriString)
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        displayName = name,
                        previewBitmap = bitmap.asImageBitmap(),
                        imageWidth = bitmap.width,
                        imageHeight = bitmap.height,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = ex.message ?: "Unable to open image") }
            }
        }
    }

    fun setStyle(style: RedactionStyle) {
        _uiState.update { it.copy(activeStyle = style) }
    }

    fun addBox(rect: NormalizedRect) {
        _uiState.update { current ->
            val box = RedactionBox(
                id = UUID.randomUUID().toString(),
                rect = rect,
                style = current.activeStyle,
            )
            current.copy(boxes = current.boxes + box, exportSummary = null)
        }
    }

    fun undoBox() {
        _uiState.update { current ->
            if (current.boxes.isEmpty()) current else current.copy(boxes = current.boxes.dropLast(1))
        }
    }

    fun clearBoxes() {
        _uiState.update { it.copy(boxes = emptyList()) }
    }

    fun exportRedacted() {
        val current = _uiState.value
        val uri = current.selectedUri ?: return
        if (current.boxes.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, errorMessage = null, exportSummary = null) }
            try {
                val outDir = if (StoragePermissionHelper.hasAllFilesAccess()) {
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Kerf").toPath()
                } else {
                    File(application.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Kerf").toPath()
                }
                val summary = withContext(dispatchers.io) {
                    ImageRedactorEngine.exportRedactedCopy(
                        contentResolver = application.contentResolver,
                        uriString = uri,
                        originalName = current.displayName,
                        boxes = current.boxes,
                        outputDir = outDir,
                    )
                }
                mediaScanHelper.scanPaths(listOf(summary.outputPath))
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportSummary = summary,
                        statusMessage = "Saved redacted copy (${File(summary.outputPath).name})",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update { it.copy(isExporting = false, errorMessage = ex.message ?: "Export failed") }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            application.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    class Factory(
        private val application: Application,
        private val mediaScanHelper: MediaScanHelper,
        private val dispatchers: CoroutineDispatchers,
        private val initialUri: String? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RedactorViewModel(application, mediaScanHelper, dispatchers, initialUri) as T
        }
    }
}
