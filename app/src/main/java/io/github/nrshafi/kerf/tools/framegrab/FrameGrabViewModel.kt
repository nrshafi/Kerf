package io.github.nrshafi.kerf.tools.framegrab

import android.app.Application
import android.net.Uri
import android.os.Environment
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FrameGrabViewModel(
    private val application: Application,
    private val mediaScanHelper: MediaScanHelper,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val extractor = VideoFrameExtractor()
    private val _uiState = MutableStateFlow(FrameGrabUiState())
    val uiState: StateFlow<FrameGrabUiState> = _uiState.asStateFlow()

    private var previewJob: Job? = null

    fun loadVideo(uri: Uri) {
        previewJob?.cancel()
        _uiState.update { it.copy(isLoadingVideo = true, errorMessage = null, previewBitmap = null) }
        viewModelScope.launch {
            try {
                val info = withContext(dispatchers.io) {
                    extractor.probeVideo(application, uri)
                }
                val firstFrame = withContext(dispatchers.io) {
                    extractor.extractPreviewBitmap(application, uri, 0L)
                }
                _uiState.update {
                    it.copy(
                        video = info,
                        currentTimestampMs = 0L,
                        previewBitmap = firstFrame,
                        isLoadingVideo = false,
                        errorMessage = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingVideo = false,
                        errorMessage = ex.message ?: "Unable to read video",
                    )
                }
            }
        }
    }

    fun seekTo(timestampMs: Long) {
        val video = _uiState.value.video ?: return
        val clamped = VideoFrameTimeMath.clampTimestampMs(timestampMs, video.durationMs)
        _uiState.update { it.copy(currentTimestampMs = clamped) }
        schedulePreviewRefresh(video.uriString.toUri(), clamped)
    }

    fun nudgeBy(deltaMs: Long) {
        val video = _uiState.value.video ?: return
        val target = VideoFrameTimeMath.stepTimestampMs(_uiState.value.currentTimestampMs, deltaMs, video.durationMs)
        _uiState.update { it.copy(currentTimestampMs = target) }
        schedulePreviewRefresh(video.uriString.toUri(), target)
    }

    private fun schedulePreviewRefresh(uri: Uri, timestampMs: Long) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(120L)
            val bitmap = withContext(dispatchers.io) {
                extractor.extractPreviewBitmap(application, uri, timestampMs)
            }
            if (bitmap != null) {
                _uiState.update { it.copy(previewBitmap = bitmap) }
            }
        }
    }

    fun exportCurrentFrame() {
        val current = _uiState.value
        val video = current.video ?: return
        _uiState.update { it.copy(isExporting = true, errorMessage = null) }
        viewModelScope.launch {
            try {
                val outDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                    .toPath()
                    .resolve("Kerf")
                val saved = withContext(dispatchers.io) {
                    val result = extractor.exportFullResPng(
                        context = application,
                        uri = video.uriString.toUri(),
                        displayName = video.displayName,
                        timestampMs = current.currentTimestampMs,
                        outputDir = outDir,
                    )
                    mediaScanHelper.scanPaths(listOf(result.outputPath))
                    result
                }
                _uiState.update { state ->
                    state.copy(
                        isExporting = false,
                        grabbedFrames = listOf(saved) + state.grabbedFrames,
                        statusMessage = "Saved frame to Pictures/Kerf",
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (ex: IOException) {
                _uiState.update { it.copy(isExporting = false, errorMessage = ex.message ?: "Unable to export frame") }
            } catch (ex: SecurityException) {
                _uiState.update { it.copy(isExporting = false, errorMessage = ex.message ?: "Permission denied") }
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
            return FrameGrabViewModel(
                application = application,
                mediaScanHelper = mediaScanHelper,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
