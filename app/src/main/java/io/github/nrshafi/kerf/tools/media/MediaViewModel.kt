package io.github.nrshafi.kerf.tools.media

import android.app.Application
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.AppPreferencesRepository
import io.github.nrshafi.kerf.core.storage.CoroutineDispatchers
import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MediaViewModel(
    private val application: Application,
    private val initialSharedUris: List<String>,
    private val imageProcessor: ImageProcessor,
    private val transformerEngine: MediaTransformerEngine,
    private val mediaScanHelper: MediaScanHelper,
    private val preferencesRepository: AppPreferencesRepository,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MediaUiState(
            isFromShareSheet = initialSharedUris.isNotEmpty(),
            hasMediaReadPermission = StoragePermissionHelper.hasMediaReadPermission(application),
            overwriteOriginal = false,
        ),
    )
    val uiState: StateFlow<MediaUiState> = _uiState.asStateFlow()

    private var conversionJob: Job? = null

    init {
        viewModelScope.launch {
            val prefs = preferencesRepository.readCurrentPreferences()
            _uiState.update { it.copy(imageQuality = prefs.defaultImageQuality) }
        }
        if (initialSharedUris.isNotEmpty()) {
            loadUris(initialSharedUris, fromShareSheet = true)
        }
    }

    fun refreshPermissions() {
        val granted = StoragePermissionHelper.hasMediaReadPermission(application)
        _uiState.update { state ->
            recomputeOverwrite(state.copy(hasMediaReadPermission = granted))
        }
    }

    fun loadUris(uriStrings: List<String>, fromShareSheet: Boolean = false) {
        if (uriStrings.isEmpty()) return
        viewModelScope.launch {
            val resolved = withContext(dispatchers.io) {
                uriStrings.distinct().mapNotNull { raw -> resolveInputItem(raw) }
            }
            _uiState.update { state ->
                val next = state.copy(
                    inputs = resolved,
                    isFromShareSheet = fromShareSheet,
                    overwriteOriginal = if (fromShareSheet) false else state.overwriteOriginal,
                    summary = null,
                    statusMessage = if (resolved.isEmpty()) "No supported image, video, or audio files selected" else null,
                )
                recomputeOverwrite(next)
            }
        }
    }

    fun removeInput(uriString: String) {
        _uiState.update { state ->
            recomputeOverwrite(state.copy(inputs = state.inputs.filterNot { it.uriString == uriString }))
        }
    }

    fun setImageMode(mode: ImageOperationMode) {
        _uiState.update { state -> recomputeOverwrite(state.copy(imageMode = mode)) }
    }

    fun setImageFormat(format: ImageOutputFormat) {
        _uiState.update { state -> recomputeOverwrite(state.copy(imageFormat = format)) }
    }

    fun setImageQuality(quality: Int) {
        val clamped = quality.coerceIn(10, 100)
        _uiState.update { it.copy(imageQuality = clamped) }
        viewModelScope.launch { preferencesRepository.setDefaultImageQuality(clamped) }
    }

    fun setImageResizeCap(cap: ImageResizeCap) {
        _uiState.update { it.copy(imageResizeCap = cap) }
    }

    fun setStripIccProfile(enabled: Boolean) {
        _uiState.update { it.copy(stripIccProfile = enabled) }
    }

    fun setVideoAudioPreset(preset: VideoAudioPreset) {
        _uiState.update { state -> recomputeOverwrite(state.copy(videoAudioPreset = preset)) }
    }

    fun setVideoResolutionCap(cap: VideoResolutionCap) {
        _uiState.update { it.copy(videoResolutionCap = cap) }
    }

    fun setVideoTargetSizePreset(preset: VideoTargetSizePreset) {
        _uiState.update { it.copy(videoTargetSizePreset = preset, bitrateRetryStep = 0) }
    }

    fun setToneMapHdrToSdr(enabled: Boolean) {
        _uiState.update { it.copy(toneMapHdrToSdr = enabled) }
    }

    fun setOverwriteOriginal(enabled: Boolean) {
        _uiState.update { state ->
            if (!state.canOverwriteSelection) {
                state.copy(overwriteOriginal = false)
            } else {
                state.copy(overwriteOriginal = enabled)
            }
        }
    }

    fun retrySmallerTarget() {
        val current = _uiState.value
        if (current.isProcessing || current.bitrateRetryStep >= 2) return
        val nextStep = (current.bitrateRetryStep + 1).coerceAtMost(2)
        val updated = current.copy(bitrateRetryStep = nextStep, summary = null)
        _uiState.value = updated
        runConversion(updated)
    }

    fun startConversion() {
        val snapshot = _uiState.value
        if (snapshot.inputs.isEmpty() || snapshot.isProcessing) return
        runConversion(snapshot)
    }

    private fun runConversion(snapshot: MediaUiState) {
        conversionJob?.cancel()
        conversionJob = viewModelScope.launch {
            val results = mutableListOf<MediaItemResult>()
            val outputPaths = mutableListOf<String>()
            val reservedPaths = mutableSetOf<String>()
            val total = snapshot.inputs.size

            try {
                snapshot.inputs.forEachIndexed { index, item ->
                    _uiState.update {
                        it.copy(
                            summary = null,
                            progress = MediaConversionProgress(
                                currentIndex = index + 1,
                                totalCount = total,
                                currentFileName = item.displayName,
                                percent = 0,
                            ),
                        )
                    }

                    val result = when (item.kind) {
                        MediaKind.IMAGE -> {
                            withContext(dispatchers.io) {
                                imageProcessor.processImage(
                                    item = item,
                                    mode = snapshot.imageMode,
                                    outputFormat = snapshot.imageFormat,
                                    quality = snapshot.imageQuality,
                                    resizeCap = snapshot.imageResizeCap,
                                    stripIccProfile = snapshot.stripIccProfile,
                                    overwriteOriginal = snapshot.overwriteOriginal && snapshot.canOverwriteSelection,
                                    reservedPaths = reservedPaths,
                                )
                            }
                        }
                        MediaKind.VIDEO, MediaKind.AUDIO -> {
                            transformerEngine.transform(
                                item = item,
                                preset = snapshot.videoAudioPreset,
                                resolutionCap = snapshot.videoResolutionCap,
                                targetSizePreset = snapshot.videoTargetSizePreset,
                                bitrateRetryStep = snapshot.bitrateRetryStep,
                                toneMapHdrToSdr = snapshot.toneMapHdrToSdr,
                                overwriteOriginal = snapshot.overwriteOriginal && snapshot.canOverwriteSelection,
                                reservedPaths = reservedPaths,
                                onProgressPercent = { pct ->
                                    _uiState.update { current ->
                                        current.copy(
                                            progress = current.progress?.copy(percent = pct),
                                        )
                                    }
                                },
                            )
                        }
                    }

                    results.add(result)
                    result.outputPath?.let { outputPaths.add(it) }
                }

                if (outputPaths.isNotEmpty()) {
                    withContext(dispatchers.io) {
                        mediaScanHelper.scanPaths(outputPaths)
                    }
                }

                val targetBytes = if (!snapshot.videoAudioPreset.isAudioOnly) {
                    snapshot.videoTargetSizePreset.targetBytes
                } else {
                    null
                }
                val canRetrySmaller = targetBytes != null &&
                    snapshot.bitrateRetryStep < 2 &&
                    results.any { it.succeeded && VideoBitrateCalculator.didOvershootTarget(it.outputBytes, targetBytes) }

                _uiState.update {
                    it.copy(
                        progress = null,
                        summary = BatchConversionSummary(
                            results = results,
                            outputUrisOrPaths = outputPaths,
                            targetSizeBytes = targetBytes,
                            canRetrySmaller = canRetrySmaller,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                _uiState.update {
                    it.copy(progress = null, statusMessage = "Conversion cancelled; partial files removed")
                }
                throw cancelled
            }
        }
    }

    fun cancelConversion() {
        conversionJob?.cancel()
        conversionJob = null
    }

    fun clearSummaryAndInputs() {
        _uiState.update { state ->
            recomputeOverwrite(
                state.copy(
                    inputs = emptyList(),
                    summary = null,
                    overwriteOriginal = false,
                ),
            )
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun resolveInputItem(uriString: String): MediaInputItem? {
        val uri = runCatching { uriString.toUri() }.getOrNull() ?: return null
        val mime = application.contentResolver.getType(uri).orEmpty()
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "media_item"
        var sizeBytes = 0L

        if (uri.scheme == "content") {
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
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                        }
                    }
                }
            } catch (_: SecurityException) {
                return null
            }
        } else if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
            if (file != null && file.exists()) {
                displayName = file.name
                sizeBytes = file.length()
            }
        }

        val kind = MediaPathPolicy.classifyMime(mime, displayName) ?: return null
        val writablePath = when (uri.scheme) {
            "file" -> uri.path?.takeIf { File(it).exists() }
            "content" -> MediaPathPolicy.resolvePrimaryExternalDocumentPath(
                uriString = uriString,
                externalStorageRoot = android.os.Environment.getExternalStorageDirectory().toPath(),
            )?.takeIf { File(it).exists() }
            else -> null
        }
        val exif = if (kind == MediaKind.IMAGE) imageProcessor.inspectExif(uri) else null

        return MediaInputItem(
            uriString = uriString,
            displayName = displayName,
            mimeType = mime,
            kind = kind,
            sizeBytes = sizeBytes,
            writableLocalPath = writablePath,
            exifSummary = exif,
        )
    }

    private fun recomputeOverwrite(state: MediaUiState): MediaUiState {
        val eligibility = MediaPathPolicy.evaluateOverwriteEligibility(
            inputs = state.inputs,
            hasAllFilesAccess = StoragePermissionHelper.hasAllFilesAccess(),
            outputExtensionFor = { item ->
                when (item.kind) {
                    MediaKind.IMAGE -> MediaPathPolicy.targetExtensionForImage(item, state.imageMode, state.imageFormat)
                    MediaKind.VIDEO, MediaKind.AUDIO -> state.videoAudioPreset.extension
                }
            },
        )
        return state.copy(
            canOverwriteSelection = eligibility.allowed,
            overwriteDisabledReason = eligibility.reason,
            overwriteOriginal = if (eligibility.allowed) state.overwriteOriginal else false,
        )
    }

    override fun onCleared() {
        conversionJob?.cancel()
    }

    class Factory(
        private val application: Application,
        private val initialSharedUris: List<String>,
        private val mediaScanHelper: MediaScanHelper,
        private val preferencesRepository: AppPreferencesRepository,
        private val dispatchers: CoroutineDispatchers,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MediaViewModel(
                application = application,
                initialSharedUris = initialSharedUris,
                imageProcessor = ImageProcessor(application),
                transformerEngine = MediaTransformerEngine(application),
                mediaScanHelper = mediaScanHelper,
                preferencesRepository = preferencesRepository,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
