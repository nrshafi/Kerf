package io.github.nrshafi.kerf.tools.archive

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
import java.io.IOException
import java.util.zip.Deflater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ArchiveViewModel(
    private val application: Application,
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ArchiveUiState())
    val uiState: StateFlow<ArchiveUiState> = _uiState.asStateFlow()

    fun setActiveTab(tab: ArchiveTab) {
        _uiState.update { it.copy(activeTab = tab, errorMessage = null) }
    }

    fun loadZipForInspection(uriString: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    selectedZipUri = uriString,
                    inspection = null,
                    selectedEntryNames = emptySet(),
                    lastExtract = null,
                    errorMessage = null,
                )
            }
            try {
                val uri = uriString.toUri()
                val name = queryDisplayName(uri) ?: "archive.zip"
                val result = withContext(dispatchers.io) {
                    val stream = application.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open ZIP file")
                    stream.use { ZipArchiveEngine.inspectZip(it, name) }
                }
                _uiState.update {
                    it.copy(isBusy = false, inspection = result)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = ex.message ?: "Failed to inspect archive")
                }
            }
        }
    }

    fun setEntrySearchQuery(query: String) {
        _uiState.update { it.copy(entrySearchQuery = query) }
    }

    fun toggleEntrySelection(name: String) {
        _uiState.update { current ->
            val updated = if (name in current.selectedEntryNames) {
                current.selectedEntryNames - name
            } else {
                current.selectedEntryNames + name
            }
            current.copy(selectedEntryNames = updated)
        }
    }

    fun clearEntrySelection() {
        _uiState.update { it.copy(selectedEntryNames = emptySet()) }
    }

    fun extractArchive(selectedOnly: Boolean) {
        val current = _uiState.value
        val uriString = current.selectedZipUri ?: return
        val inspection = current.inspection ?: return
        val filterNames = if (selectedOnly && current.selectedEntryNames.isNotEmpty()) {
            current.selectedEntryNames
        } else {
            null
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, lastExtract = null) }
            try {
                val baseDir = if (StoragePermissionHelper.hasAllFilesAccess()) {
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "KerfArchives")
                } else {
                    File(application.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "KerfArchives")
                }
                val folderStem = SafeFileOps.splitName(inspection.archiveName).first
                    .replace(Regex("[^a-zA-Z0-9._-]+"), "_")
                    .ifBlank { "extracted" }
                val targetDir = SafeFileOps.resolveUniquePath(baseDir.toPath(), folderStem)
                val summary = withContext(dispatchers.io) {
                    val stream = application.contentResolver.openInputStream(uriString.toUri())
                        ?: throw IOException("Unable to open ZIP file")
                    stream.use {
                        ZipArchiveEngine.extractEntries(it, targetDir, filterNames)
                    }
                }
                mediaScanHelper.scanPaths(summary.extractedFiles)
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        lastExtract = summary,
                        statusMessage = "Extracted ${summary.extractedFiles.size} file(s)" +
                            if (summary.skippedUnsafe > 0) " · ${summary.skippedUnsafe} unsafe skipped" else "",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = ex.message ?: "Extraction failed")
                }
            }
        }
    }

    fun addCreateSources(uris: List<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val added = withContext(dispatchers.io) {
                uris.distinct().map { raw ->
                    val uri = raw.toUri()
                    val (name, size) = queryNameAndSize(uri)
                    ArchiveSourceFile(uriString = raw, displayName = name, sizeBytes = size)
                }
            }
            _uiState.update { current ->
                val merged = (current.createSources + added).distinctBy { it.uriString }
                current.copy(createSources = merged, lastCreatedZipPath = null)
            }
        }
    }

    fun removeCreateSource(uriString: String) {
        _uiState.update { current ->
            current.copy(createSources = current.createSources.filter { it.uriString != uriString })
        }
    }

    fun setOutputArchiveName(name: String) {
        _uiState.update { it.copy(outputArchiveName = name) }
    }

    fun setStoreOnly(storeOnly: Boolean) {
        _uiState.update { it.copy(storeOnly = storeOnly) }
    }

    fun createZipToDefaultFolder() {
        val current = _uiState.value
        if (current.createSources.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorMessage = null, lastCreatedZipPath = null) }
            try {
                val baseDir = if (StoragePermissionHelper.hasAllFilesAccess()) {
                    File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "KerfArchives").toPath()
                } else {
                    File(application.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "KerfArchives").toPath()
                }
                val rawFileName = current.outputArchiveName.trim().ifBlank { "kerf_archive.zip" }
                val finalName = if (rawFileName.endsWith(".zip", ignoreCase = true)) rawFileName else "$rawFileName.zip"
                val level = if (current.storeOnly) Deflater.NO_COMPRESSION else Deflater.DEFAULT_COMPRESSION
                val (outPath, size) = withContext(dispatchers.io) {
                    java.nio.file.Files.createDirectories(baseDir)
                    val target = SafeFileOps.resolveUniquePath(baseDir, finalName)
                    val pairs = current.createSources.map { src ->
                        src.displayName to {
                            application.contentResolver.openInputStream(src.uriString.toUri())
                                ?: throw IOException("Cannot read ${src.displayName}")
                        }
                    }
                    java.nio.file.Files.newOutputStream(target).use { out ->
                        ZipArchiveEngine.createZip(pairs, out, level)
                    }
                    target.toString() to java.nio.file.Files.size(target)
                }
                mediaScanHelper.scanPaths(listOf(outPath))
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        lastCreatedZipPath = outPath,
                        lastCreatedZipBytes = size,
                        statusMessage = "Created ${File(outPath).name}",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(isBusy = false, errorMessage = ex.message ?: "Failed to create ZIP")
                }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun queryDisplayName(uri: Uri): String? = queryNameAndSize(uri).first.takeIf { it.isNotBlank() }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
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
            // Fall back to URI segment.
        }
        return name to size
    }

    class Factory(
        private val application: Application,
        private val mediaScanHelper: MediaScanHelper,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ArchiveViewModel(application, mediaScanHelper, dispatchers) as T
        }
    }
}
