package io.github.nrshafi.kerf.tools.regexlab

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class RegexLabViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(RegexLabUiState())
    val uiState: StateFlow<RegexLabUiState> = _uiState.asStateFlow()

    fun onPatternChanged(pattern: String) {
        _uiState.update { it.copy(pattern = pattern) }
    }

    fun onSampleTextChanged(text: String) {
        _uiState.update { it.copy(sampleText = text) }
    }

    fun onReplacementChanged(replacement: String) {
        _uiState.update { it.copy(replacement = replacement) }
    }

    fun toggleShowReplace() {
        _uiState.update { it.copy(showReplace = !it.showReplace) }
    }

    fun toggleIgnoreCase() {
        _uiState.update { it.copy(flags = it.flags.copy(ignoreCase = !it.flags.ignoreCase)) }
    }

    fun toggleMultiline() {
        _uiState.update { it.copy(flags = it.flags.copy(multiline = !it.flags.multiline)) }
    }

    fun toggleDotAll() {
        _uiState.update { it.copy(flags = it.flags.copy(dotMatchesAll = !it.flags.dotMatchesAll)) }
    }

    fun applyPreset(preset: RegexPreset) {
        _uiState.update { it.copy(pattern = preset.pattern, sampleText = preset.sampleText) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RegexLabViewModel() as T
        }
    }
}
