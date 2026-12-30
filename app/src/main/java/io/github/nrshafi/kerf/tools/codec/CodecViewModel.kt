package io.github.nrshafi.kerf.tools.codec

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class CodecViewModel(
    private val clockMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CodecUiState())
    val uiState: StateFlow<CodecUiState> = _uiState.asStateFlow()

    fun setTab(tab: CodecTab) {
        _uiState.update { recompute(it.copy(activeTab = tab, errorMessage = null)) }
    }

    fun onInputChanged(raw: String) {
        _uiState.update { recompute(it.copy(inputText = raw)) }
    }

    fun toggleDecodeMode() {
        _uiState.update { recompute(it.copy(isDecodeMode = !it.isDecodeMode)) }
    }

    fun toggleBase64UrlSafe() {
        _uiState.update { recompute(it.copy(base64UrlSafe = !it.base64UrlSafe)) }
    }

    fun toggleBase64NoPadding() {
        _uiState.update { recompute(it.copy(base64NoPadding = !it.base64NoPadding)) }
    }

    fun toggleUrlPlusForSpace() {
        _uiState.update { recompute(it.copy(urlUsePlusForSpace = !it.urlUsePlusForSpace)) }
    }

    fun toggleHexSpacedUppercase() {
        _uiState.update { recompute(it.copy(hexSpacedUppercase = !it.hexSpacedUppercase)) }
    }

    fun swapInputAndOutput() {
        _uiState.update { current ->
            if (current.outputText.isEmpty() || current.activeTab == CodecTab.JWT) return@update current
            recompute(
                current.copy(
                    inputText = current.outputText,
                    isDecodeMode = !current.isDecodeMode,
                ),
            )
        }
    }

    fun clear() {
        _uiState.update { current ->
            current.copy(inputText = "", outputText = "", errorMessage = null, jwtInspection = null)
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun recompute(state: CodecUiState): CodecUiState {
        if (state.inputText.isEmpty()) {
            return state.copy(outputText = "", errorMessage = null, jwtInspection = null)
        }
        return when (state.activeTab) {
            CodecTab.BASE64 -> {
                if (!state.isDecodeMode) {
                    val out = CodecAndJwtEngine.encodeBase64(state.inputText, state.base64UrlSafe, state.base64NoPadding)
                    state.copy(outputText = out, errorMessage = null, jwtInspection = null)
                } else {
                    CodecAndJwtEngine.decodeBase64(state.inputText, state.base64UrlSafe).fold(
                        onSuccess = { state.copy(outputText = it, errorMessage = null, jwtInspection = null) },
                        onFailure = { state.copy(outputText = "", errorMessage = it.message, jwtInspection = null) },
                    )
                }
            }
            CodecTab.URL -> {
                if (!state.isDecodeMode) {
                    val out = CodecAndJwtEngine.encodeUrl(state.inputText, state.urlUsePlusForSpace)
                    state.copy(outputText = out, errorMessage = null, jwtInspection = null)
                } else {
                    CodecAndJwtEngine.decodeUrl(state.inputText).fold(
                        onSuccess = { state.copy(outputText = it, errorMessage = null, jwtInspection = null) },
                        onFailure = { state.copy(outputText = "", errorMessage = it.message, jwtInspection = null) },
                    )
                }
            }
            CodecTab.HEX -> {
                if (!state.isDecodeMode) {
                    val out = CodecAndJwtEngine.encodeHex(state.inputText, state.hexSpacedUppercase)
                    state.copy(outputText = out, errorMessage = null, jwtInspection = null)
                } else {
                    CodecAndJwtEngine.decodeHex(state.inputText).fold(
                        onSuccess = { state.copy(outputText = it, errorMessage = null, jwtInspection = null) },
                        onFailure = { state.copy(outputText = "", errorMessage = it.message, jwtInspection = null) },
                    )
                }
            }
            CodecTab.JWT -> {
                val info = CodecAndJwtEngine.inspectJwt(state.inputText, nowMillis = clockMillis())
                state.copy(outputText = "", errorMessage = info.errorMessage, jwtInspection = info)
            }
        }
    }

    class Factory : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CodecViewModel() as T
        }
    }
}
