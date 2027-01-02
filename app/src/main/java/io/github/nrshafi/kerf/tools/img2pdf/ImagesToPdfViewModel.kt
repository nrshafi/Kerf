package io.github.nrshafi.kerf.tools.img2pdf

import android.app.Application
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ImagesToPdfViewModel(
    private val application: Application,
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
    private val initialUris: List<String> = emptyList(),
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImagesToPdfUiState())
    val uiState: StateFlow<ImagesToPdfUiState> = _uiState.asStateFlow()

    init {
        if (initialUris.isNotEmpty()) {
            val resolved = initialUris.map { raw ->
                io.github.nrshafi.kerf.core.storage.FileShareHelper
                    .resolveReadableUri(application, raw)
                    .toString()
            }
            addImages(resolved)
        }
    }

    fun addImages(uriStrings: List<String>) {
        if (uriStrings.isEmpty()) return
        viewModelScope.launch {
            val loaded = withContext(dispatchers.io) {
                uriStrings.distinct().map { raw ->
                    val (name, size) = queryNameAndSize(raw.toUri())
                    PdfImageEntry(uriString = raw, displayName = name, sizeBytes = size)
                }
            }
            _uiState.update { current ->
                current.copy(
                    images = (current.images + loaded).distinctBy { it.uriString },
                    summary = null,
                    errorMessage = null,
                )
            }
        }
    }

    fun moveImage(index: Int, delta: Int) {
        _uiState.update { current ->
            val list = current.images.toMutableList()
            val target = (index + delta).coerceIn(0, list.lastIndex)
            if (index !in list.indices || target == index) return@update current
            val item = list.removeAt(index)
            list.add(target, item)
            current.copy(images = list, summary = null)
        }
    }

    fun removeImage(uriString: String) {
        _uiState.update { current ->
            current.copy(images = current.images.filter { it.uriString != uriString }, summary = null)
        }
    }

    fun setPagePreset(preset: PdfPagePreset) {
        _uiState.update { it.copy(pagePreset = preset) }
    }

    fun setMarginPreset(preset: PdfMarginPreset) {
        _uiState.update { it.copy(marginPreset = preset) }
    }

    fun setJpegQuality(quality: Int) {
        _uiState.update { it.copy(jpegQuality = quality.coerceIn(50, 95)) }
    }

    fun setOutputFileName(name: String) {
        _uiState.update { it.copy(outputFileName = name) }
    }

    fun buildPdf() {
        val current = _uiState.value
        if (current.images.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBuilding = true,
                    currentPage = 0,
                    totalPages = current.images.size,
                    summary = null,
                    errorMessage = null,
                )
            }
            try {
                val baseDir = if (StoragePermissionHelper.hasAllFilesAccess()) {
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "KerfPDF").toPath()
                } else {
                    File(application.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "KerfPDF").toPath()
                }
                val rawName = current.outputFileName.trim().ifBlank { "kerf_document.pdf" }
                val finalName = if (rawName.endsWith(".pdf", ignoreCase = true)) rawName else "$rawName.pdf"
                val (outputPath, pages, bytes) = withContext(dispatchers.io) {
                    Files.createDirectories(baseDir)
                    val target = SafeFileOps.resolveUniquePath(baseDir, finalName)
                    val count = Files.newOutputStream(target).use { out ->
                        ImagesToPdfEngine.buildPdf(
                            contentResolver = application.contentResolver,
                            entries = current.images,
                            pagePreset = current.pagePreset,
                            marginPreset = current.marginPreset,
                            jpegQuality = current.jpegQuality,
                            outputStream = out,
                            onProgress = { cur, total ->
                                _uiState.update { it.copy(currentPage = cur, totalPages = total) }
                            },
                        )
                    }
                    Triple(target.toString(), count, Files.size(target))
                }
                mediaScanHelper.scanPaths(listOf(outputPath))
                _uiState.update {
                    it.copy(
                        isBuilding = false,
                        summary = PdfBuildSummary(outputPath = outputPath, pageCount = pages, sizeBytes = bytes),
                        statusMessage = "Saved ${File(outputPath).name}",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(isBuilding = false, errorMessage = ex.message ?: "Failed to build PDF")
                }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "image"
        var size = 0L
        try {
            application.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        } catch (_: Exception) {
            // Keep fallback.
        }
        return name to size
    }

    class Factory(
        private val application: Application,
        private val mediaScanHelper: MediaScanHelper,
        private val dispatchers: CoroutineDispatchers,
        private val initialUris: List<String> = emptyList(),
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ImagesToPdfViewModel(application, mediaScanHelper, dispatchers, initialUris) as T
        }
    }
}
