package io.github.nrshafi.kerf.tools.textdiff

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import java.io.IOException
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TextDiffViewModel(
    private val application: Application,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TextDiffUiState())
    val uiState: StateFlow<TextDiffUiState> = _uiState.asStateFlow()

    fun onOriginalChanged(text: String) {
        _uiState.update { it.copy(originalText = text) }
        recompute()
    }

    fun onModifiedChanged(text: String) {
        _uiState.update { it.copy(modifiedText = text) }
        recompute()
    }

    fun swapInputs() {
        _uiState.update { state ->
            state.copy(originalText = state.modifiedText, modifiedText = state.originalText)
        }
        recompute()
    }

    fun toggleIgnoreCase() {
        _uiState.update { it.copy(ignoreCase = !it.ignoreCase) }
        recompute()
    }

    fun toggleIgnoreWhitespace() {
        _uiState.update { it.copy(ignoreWhitespace = !it.ignoreWhitespace) }
        recompute()
    }

    fun toggleChangesOnly() {
        _uiState.update { it.copy(changesOnly = !it.changesOnly) }
    }

    fun clearAll() {
        _uiState.value = TextDiffUiState()
    }

    fun loadFileInto(uri: Uri, isOriginal: Boolean) {
        viewModelScope.launch {
            try {
                val text = withContext(dispatchers.io) {
                    application.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = stream.readBytes()
                        if (bytes.size > MAX_INPUT_BYTES) {
                            throw IOException("File exceeds 512 KB limit")
                        }
                        String(bytes, StandardCharsets.UTF_8)
                    } ?: throw IOException("Unable to read file")
                }
                if (isOriginal) onOriginalChanged(text) else onModifiedChanged(text)
                _uiState.update { it.copy(statusMessage = "Loaded file into ${if (isOriginal) "Original" else "Modified"}") }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update { it.copy(statusMessage = ex.message ?: "Unable to read file") }
            }
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun recompute() {
        val current = _uiState.value
        val options = TextDiffOptions(
            ignoreCase = current.ignoreCase,
            ignoreWhitespace = current.ignoreWhitespace,
        )
        viewModelScope.launch {
            val result = withContext(dispatchers.default) {
                TextDiffEngine.diff(current.originalText, current.modifiedText, options)
            }
            _uiState.update { it.copy(result = result) }
        }
    }

    companion object {
        private const val MAX_INPUT_BYTES = 512 * 1024
    }

    class Factory(
        private val application: Application,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TextDiffViewModel(application = application, dispatchers = dispatchers) as T
        }
    }
}
