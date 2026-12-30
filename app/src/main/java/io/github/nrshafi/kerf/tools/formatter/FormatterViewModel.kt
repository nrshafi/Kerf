package io.github.nrshafi.kerf.tools.formatter

import android.app.Application
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FormatterViewModel(
    private val application: Application,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(FormatterUiState())
    val uiState: StateFlow<FormatterUiState> = _uiState.asStateFlow()

    fun setFormat(format: DataFormatKind) {
        _uiState.update { it.copy(selectedFormat = format) }
    }

    fun onInputChanged(raw: String) {
        _uiState.update { it.copy(rawInput = raw) }
    }

    fun loadFromUri(uriString: String) {
        viewModelScope.launch {
            val loaded = withContext(dispatchers.io) {
                try {
                    application.contentResolver.openInputStream(uriString.toUri())?.use { stream ->
                        val bytes = stream.readBytes()
                        if (bytes.size > 2 * 1024 * 1024) {
                            return@withContext null
                        }
                        String(bytes, StandardCharsets.UTF_8)
                    }
                } catch (_: Exception) {
                    null
                }
            }
            if (loaded != null) {
                _uiState.update { it.copy(rawInput = loaded, result = null, statusMessage = "File loaded") }
            } else {
                _uiState.update { it.copy(statusMessage = "Unable to load file (max 2 MB UTF-8)") }
            }
        }
    }

    fun formatPretty() {
        val current = _uiState.value
        val result = StructuredFormatterEngine.formatPretty(current.rawInput, current.selectedFormat)
        _uiState.update { it.copy(result = result) }
    }

    fun minify() {
        val current = _uiState.value
        val result = StructuredFormatterEngine.minify(current.rawInput, current.selectedFormat)
        _uiState.update { it.copy(result = result) }
    }

    fun convertCsvToJson() {
        val current = _uiState.value
        val result = StructuredFormatterEngine.convertCsvToJson(current.rawInput)
        _uiState.update { it.copy(result = result) }
    }

    fun clear() {
        _uiState.update { FormatterUiState(selectedFormat = it.selectedFormat) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val application: Application,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return FormatterViewModel(application, dispatchers) as T
        }
    }
}
