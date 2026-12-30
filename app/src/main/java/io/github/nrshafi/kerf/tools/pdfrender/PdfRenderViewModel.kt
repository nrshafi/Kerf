package io.github.nrshafi.kerf.tools.pdfrender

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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PdfRenderViewModel(
    private val application: Application,
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PdfRenderUiState())
    val uiState: StateFlow<PdfRenderUiState> = _uiState.asStateFlow()

    fun loadPdf(uriString: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedPdfUri = uriString,
                    pageCount = 0,
                    summary = null,
                    errorMessage = null,
                )
            }
            try {
                val uri = uriString.toUri()
                val name = queryDisplayName(uri) ?: "document.pdf"
                val count = withContext(dispatchers.io) {
                    PdfRenderEngine.probePageCount(application.contentResolver, uriString)
                }
                _uiState.update {
                    it.copy(pdfName = name, pageCount = count, pageRangeSpec = "")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update { it.copy(errorMessage = ex.message ?: "Unable to read PDF") }
            }
        }
    }

    fun setPageRangeSpec(spec: String) {
        _uiState.update { it.copy(pageRangeSpec = spec, errorMessage = null) }
    }

    fun setScale(scale: PdfRenderScale) {
        _uiState.update { it.copy(scale = scale) }
    }

    fun renderPages() {
        val current = _uiState.value
        val uri = current.selectedPdfUri ?: return
        val parsed = PdfPageRangeParser.parsePageSelection(current.pageRangeSpec, current.pageCount)
        val indices = parsed.getOrElse { ex ->
            _uiState.update { it.copy(errorMessage = ex.message ?: "Invalid page selection") }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRendering = true,
                    currentPage = 0,
                    totalSelectedPages = indices.size,
                    summary = null,
                    errorMessage = null,
                )
            }
            try {
                val outDir = if (StoragePermissionHelper.hasAllFilesAccess()) {
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Kerf/PDF").toPath()
                } else {
                    File(application.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Kerf/PDF").toPath()
                }
                val stem = SafeFileOps.splitName(current.pdfName).first
                    .replace(Regex("[^a-zA-Z0-9._-]+"), "_")
                    .ifBlank { "pdf" }
                val summary = withContext(dispatchers.io) {
                    PdfRenderEngine.renderPagesToPng(
                        contentResolver = application.contentResolver,
                        uriString = uri,
                        pdfStem = stem,
                        pageIndices = indices,
                        scale = current.scale,
                        outputDir = outDir,
                        onProgress = { cur, total ->
                            _uiState.update { it.copy(currentPage = cur, totalSelectedPages = total) }
                        },
                    )
                }
                mediaScanHelper.scanPaths(summary.outputFiles)
                _uiState.update {
                    it.copy(
                        isRendering = false,
                        summary = summary,
                        statusMessage = "Rendered ${summary.outputFiles.size} PNG page(s)",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update { it.copy(isRendering = false, errorMessage = ex.message ?: "Rendering failed") }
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
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PdfRenderViewModel(application, mediaScanHelper, dispatchers) as T
        }
    }
}
