package io.github.nrshafi.kerf.tools.urlclean

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class UrlCleanerUiState(
    val rawInput: String = "",
    val result: UrlSanitizeResult = UrlSanitizeResult(
        originalInput = "",
        cleanedFullText = "",
        entries = emptyList(),
    ),
    val shareLinkOnly: Boolean = true,
    val statusMessage: String? = null,
) {
    fun effectiveOutputText(): String {
        return if (shareLinkOnly && result.hasSurroundingText && result.primaryCleanedUrl != null) {
            result.primaryCleanedUrl.orEmpty()
        } else {
            result.cleanedFullText
        }
    }
}

class UrlCleanerViewModel(
    initialSharedText: String,
) : ViewModel() {

    private val _uiState = MutableStateFlow(buildState(initialSharedText, shareLinkOnly = true))
    val uiState: StateFlow<UrlCleanerUiState> = _uiState.asStateFlow()

    fun onInputChanged(newText: String) {
        _uiState.update { current ->
            buildState(newText, shareLinkOnly = current.shareLinkOnly)
        }
    }

    fun clearInput() {
        _uiState.value = UrlCleanerUiState()
    }

    fun setShareLinkOnly(linkOnly: Boolean) {
        _uiState.update { it.copy(shareLinkOnly = linkOnly) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun buildState(text: String, shareLinkOnly: Boolean): UrlCleanerUiState {
        return UrlCleanerUiState(
            rawInput = text,
            result = UrlSanitizerEngine.sanitizeText(text),
            shareLinkOnly = shareLinkOnly,
            statusMessage = null,
        )
    }

    class Factory(
        private val initialSharedText: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return UrlCleanerViewModel(initialSharedText = initialSharedText) as T
        }
    }
}
