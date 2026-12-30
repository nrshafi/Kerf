package io.github.nrshafi.kerf.tools.md2pdf

import android.app.Application
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import java.io.IOException
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MarkdownToPdfViewModel(
    private val application: Application,
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val exporter = MarkdownPdfExporter()
    private val _uiState = MutableStateFlow(MarkdownToPdfUiState())
    val uiState: StateFlow<MarkdownToPdfUiState> = _uiState.asStateFlow()

    fun onMarkdownChanged(text: String) {
        _uiState.update { it.copy(markdownText = text, errorMessage = null) }
    }

    fun onFileNameStemChanged(stem: String) {
        _uiState.update { it.copy(fileNameStem = stem) }
    }

    fun setPageSize(pageSize: MarkdownPageSize) {
        _uiState.update { it.copy(pageSize = pageSize) }
    }

    fun setFontScale(fontScale: MarkdownFontScale) {
        _uiState.update { it.copy(fontScale = fontScale) }
    }

    fun setPreviewMode(preview: Boolean) {
        _uiState.update { it.copy(previewMode = preview) }
    }

    fun loadFromUri(uri: Uri) {
        viewModelScope.launch {
            try {
                val content = withContext(dispatchers.io) {
                    application.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = stream.readBytes()
                        if (bytes.size > MAX_INPUT_BYTES) {
                            throw IOException("File exceeds 512 KB offline editor limit")
                        }
                        String(bytes, StandardCharsets.UTF_8)
                    } ?: throw IOException("Unable to read selected file")
                }
                val stem = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.substringBeforeLast('.')
                    ?.takeIf { it.isNotBlank() }
                    ?: "document"
                _uiState.update {
                    it.copy(
                        markdownText = content,
                        fileNameStem = stem,
                        errorMessage = null,
                        statusMessage = "Loaded Markdown file",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update { it.copy(errorMessage = ex.message ?: "Unable to open file") }
            }
        }
    }

    fun exportPdf() {
        val current = _uiState.value
        _uiState.update { it.copy(isExporting = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val outDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                    .toPath()
                    .resolve("KerfPDF")
                val result = withContext(dispatchers.io) {
                    val saved = exporter.export(
                        markdown = current.markdownText,
                        fileNameStem = current.fileNameStem,
                        pageSize = current.pageSize,
                        fontScale = current.fontScale,
                        outputDir = outDir,
                    )
                    mediaScanHelper.scanPaths(listOf(saved.outputPath))
                    saved
                }
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastExport = result,
                        statusMessage = "Saved PDF to Documents/KerfPDF",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: IOException) {
                _uiState.update { it.copy(isExporting = false, errorMessage = ex.message ?: "Unable to save PDF") }
            } catch (ex: SecurityException) {
                _uiState.update { it.copy(isExporting = false, errorMessage = ex.message ?: "Permission denied") }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    companion object {
        private const val MAX_INPUT_BYTES = 512 * 1024
    }

    class Factory(
        private val application: Application,
        private val mediaScanHelper: MediaScanHelper,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MarkdownToPdfViewModel(
                application = application,
                mediaScanHelper = mediaScanHelper,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
