package io.github.nrshafi.kerf.tools.urlclean

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class UrlCleanerUiState(
    val rawInput: String = "",
    val result: UrlSanitizeResult = UrlSanitizeResult(
        originalInput = "",
        cleanedFullText = "",
        entries = emptyList(),
    ),
    val shareLinkOnly: Boolean = true,
    val stripAllParams: Boolean = false,
    val manualRemoveKeys: Set<String> = emptySet(),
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

    private val _uiState = MutableStateFlow(
        buildState(
            text = initialSharedText,
            shareLinkOnly = true,
            stripAllParams = false,
            manualRemoveKeys = emptySet(),
        ),
    )
    val uiState: StateFlow<UrlCleanerUiState> = _uiState.asStateFlow()

    fun onInputChanged(newText: String) {
        _uiState.update { current ->
            buildState(
                text = newText,
                shareLinkOnly = current.shareLinkOnly,
                stripAllParams = current.stripAllParams,
                manualRemoveKeys = if (newText == current.rawInput) current.manualRemoveKeys else emptySet(),
            )
        }
    }

    fun clearInput() {
        _uiState.value = UrlCleanerUiState()
    }

    fun setShareLinkOnly(linkOnly: Boolean) {
        _uiState.update { it.copy(shareLinkOnly = linkOnly) }
    }

    fun setStripAllParams(stripAll: Boolean) {
        _uiState.update { current ->
            buildState(
                text = current.rawInput,
                shareLinkOnly = current.shareLinkOnly,
                stripAllParams = stripAll,
                manualRemoveKeys = current.manualRemoveKeys,
            )
        }
    }

    fun toggleManualRemoveKey(key: String) {
        val normalized = key.lowercase(Locale.US)
        _uiState.update { current ->
            val updated = if (normalized in current.manualRemoveKeys) {
                current.manualRemoveKeys - normalized
            } else {
                current.manualRemoveKeys + normalized
            }
            buildState(
                text = current.rawInput,
                shareLinkOnly = current.shareLinkOnly,
                stripAllParams = false,
                manualRemoveKeys = updated,
            )
        }
    }

    fun resetManualRemovals() {
        _uiState.update { current ->
            buildState(
                text = current.rawInput,
                shareLinkOnly = current.shareLinkOnly,
                stripAllParams = false,
                manualRemoveKeys = emptySet(),
            )
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun buildState(
        text: String,
        shareLinkOnly: Boolean,
        stripAllParams: Boolean,
        manualRemoveKeys: Set<String>,
    ): UrlCleanerUiState {
        return UrlCleanerUiState(
            rawInput = text,
            result = UrlSanitizerEngine.sanitizeText(
                input = text,
                options = UrlSanitizeOptions(
                    stripAllParams = stripAllParams,
                    manualRemoveKeys = manualRemoveKeys,
                ),
            ),
            shareLinkOnly = shareLinkOnly,
            stripAllParams = stripAllParams,
            manualRemoveKeys = manualRemoveKeys,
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
