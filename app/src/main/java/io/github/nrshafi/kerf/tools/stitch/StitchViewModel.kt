package io.github.nrshafi.kerf.tools.stitch

import android.app.Application
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StitchViewModel(
    private val application: Application,
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val engine = ImageStitcherEngine()
    private val _uiState = MutableStateFlow(StitchUiState())
    val uiState: StateFlow<StitchUiState> = _uiState.asStateFlow()

    fun addImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val probed = withContext(dispatchers.io) {
                uris.mapNotNull { engine.probeImage(application, it) }
            }
            if (probed.isEmpty()) {
                _uiState.update { it.copy(statusMessage = "Could not read selected image(s)") }
                return@launch
            }
            _uiState.update { state ->
                val existing = state.items.map { it.uriString }.toSet()
                val added = probed.filter { it.uriString !in existing }
                state.copy(items = state.items + added, output = null, errorMessage = null)
            }
        }
    }

    fun moveItem(index: Int, delta: Int) {
        _uiState.update { state ->
            val target = (index + delta).coerceIn(0, state.items.lastIndex)
            if (index !in state.items.indices || target == index) return@update state
            val list = state.items.toMutableList()
            val item = list.removeAt(index)
            list.add(target, item)
            state.copy(items = list, output = null)
        }
    }

    fun removeItem(index: Int) {
        _uiState.update { state ->
            if (index !in state.items.indices) return@update state
            val list = state.items.toMutableList()
            list.removeAt(index)
            state.copy(items = list, output = null)
        }
    }

    fun clearAll() {
        _uiState.update { it.copy(items = emptyList(), output = null, errorMessage = null) }
    }

    fun setDirection(direction: StitchDirection) {
        _uiState.update { it.copy(direction = direction, output = null) }
    }

    fun setFormat(format: StitchOutputFormat) {
        _uiState.update { state ->
            val bg = if (format == StitchOutputFormat.JPEG && state.background == StitchBackground.TRANSPARENT) {
                StitchBackground.WHITE
            } else {
                state.background
            }
            state.copy(outputFormat = format, background = bg, output = null)
        }
    }

    fun setBackground(background: StitchBackground) {
        _uiState.update { it.copy(background = background, output = null) }
    }

    fun setGapPx(gapPx: Int) {
        _uiState.update { it.copy(gapPx = gapPx, output = null) }
    }

    fun setPaddingPx(paddingPx: Int) {
        _uiState.update { it.copy(paddingPx = paddingPx, output = null) }
    }

    fun stitch() {
        val current = _uiState.value
        if (current.items.size < 2) {
            _uiState.update { it.copy(errorMessage = "Add at least two images to stitch") }
            return
        }
        _uiState.update { it.copy(isStitching = true, errorMessage = null, output = null) }
        viewModelScope.launch {
            try {
                val outDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                    .toPath()
                    .resolve("Kerf")
                val result = withContext(dispatchers.io) {
                    val saved = engine.stitchToDirectory(
                        context = application,
                        items = current.items,
                        direction = current.direction,
                        format = current.outputFormat,
                        background = current.background,
                        gapPx = current.gapPx,
                        paddingPx = current.paddingPx,
                        outputDir = outDir,
                    )
                    mediaScanHelper.scanPaths(listOf(saved.outputPath))
                    saved
                }
                _uiState.update {
                    it.copy(
                        isStitching = false,
                        output = result,
                        statusMessage = "Saved stitched image to Pictures/Kerf",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: IOException) {
                _uiState.update { it.copy(isStitching = false, errorMessage = ex.message ?: "Unable to save stitched image") }
            } catch (ex: SecurityException) {
                _uiState.update { it.copy(isStitching = false, errorMessage = ex.message ?: "Permission denied") }
            } catch (ex: OutOfMemoryError) {
                _uiState.update { it.copy(isStitching = false, errorMessage = "Not enough memory for these image dimensions") }
            }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(
        private val application: Application,
        private val mediaScanHelper: MediaScanHelper,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StitchViewModel(
                application = application,
                mediaScanHelper = mediaScanHelper,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
