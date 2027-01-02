package io.github.nrshafi.kerf.tools.checksum

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChecksumViewModel(
    private val application: Application,
    private val dispatchers: CoroutineDispatchers,
    private val initialPathOrUri: String? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChecksumUiState())
    val uiState: StateFlow<ChecksumUiState> = _uiState.asStateFlow()

    init {
        if (!initialPathOrUri.isNullOrBlank()) {
            val resolved = io.github.nrshafi.kerf.core.storage.FileShareHelper
                .resolveReadableUri(application, initialPathOrUri)
                .toString()
            inspectUri(resolved)
        }
    }

    fun inspectUri(uriString: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedUri = uriString,
                    isHashing = true,
                    progressFraction = 0f,
                    report = null,
                    verification = HashVerificationState.None,
                    errorMessage = null,
                )
            }
            try {
                val uri = uriString.toUri()
                val (name, size) = queryNameAndSize(uri)
                val report = withContext(dispatchers.io) {
                    val stream = application.contentResolver.openInputStream(uri)
                        ?: throw IOException("Unable to open file")
                    ChecksumEngine.computeReport(
                        inputStream = stream,
                        fileName = name,
                        expectedSizeBytes = size,
                        onProgress = { frac -> _uiState.update { it.copy(progressFraction = frac) } },
                    )
                }
                _uiState.update { current ->
                    current.copy(
                        isHashing = false,
                        progressFraction = 1f,
                        report = report,
                        verification = ChecksumEngine.verifyExpectedHash(current.expectedHashInput, report),
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(isHashing = false, errorMessage = ex.message ?: "Hashing failed")
                }
            }
        }
    }

    fun onExpectedHashChanged(raw: String) {
        _uiState.update { current ->
            val verification = current.report?.let { ChecksumEngine.verifyExpectedHash(raw, it) }
                ?: HashVerificationState.None
            current.copy(expectedHashInput = raw, verification = verification)
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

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
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0 && !c.isNull(nIdx)) name = c.getString(nIdx)
                    if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
                }
            }
        } catch (_: Exception) {
            // Keep defaults.
        }
        return name to size
    }

    class Factory(
        private val application: Application,
        private val dispatchers: CoroutineDispatchers,
        private val initialPathOrUri: String? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChecksumViewModel(application, dispatchers, initialPathOrUri) as T
        }
    }
}
