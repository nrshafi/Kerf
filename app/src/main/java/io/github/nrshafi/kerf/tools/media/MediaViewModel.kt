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
import java.time.LocalDateTime

class MediaViewModel(
    private val application: Application,
    private val initialSharedUris: List<String>,
    private val initialOpenExifEdit: Boolean = false,
    private val initialPresetHint: String? = null,
    private val imageProcessor: ImageProcessor,
    private val exifEditorEngine: ExifEditorEngine,
    private val transformerEngine: MediaTransformerEngine,
    private val mediaScanHelper: MediaScanHelper,
    private val preferencesRepository: AppPreferencesRepository,
    private val dispatchers: CoroutineDispatchers,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MediaUiState(
            isFromShareSheet = initialSharedUris.isNotEmpty(),
            hasMediaReadPermission = StoragePermissionHelper.hasMediaReadPermission(application),
            imageMode = when {
                initialOpenExifEdit -> ImageOperationMode.EDIT_SHIFT
                initialPresetHint?.equals("COMPRESS", ignoreCase = true) == true -> ImageOperationMode.CONVERT_COMPRESS
                else -> ImageOperationMode.STRIP_EXIF_ONLY
            },
            videoAudioPreset = initialPresetHint?.let { hint ->
                VideoAudioPreset.entries.firstOrNull { it.name.equals(hint, ignoreCase = true) }
            } ?: VideoAudioPreset.MP4_H264_AAC,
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
            val normalized = initialSharedUris.map { raw ->
                if (raw.startsWith("/")) {
                    io.github.nrshafi.kerf.core.storage.FileShareHelper.resolveReadableUri(application, raw).toString()
                } else {
                    raw
                }
            }
            loadUris(normalized, fromShareSheet = true)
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
            val (resolved, singleDraft) = withContext(dispatchers.io) {
                val items = uriStrings.distinct().mapNotNull { raw -> resolveInputItem(raw) }
                val images = items.filter { it.kind == MediaKind.IMAGE }
                val draft = if (images.size == 1) exifEditorEngine.readEditableExif(images.first()) else null
                items to draft
            }
            _uiState.update { state ->
                val images = resolved.filter { it.kind == MediaKind.IMAGE }
                val singleVideo = resolved.singleOrNull()?.takeIf { it.kind == MediaKind.VIDEO && it.durationMs > 1_000L }
                val nextSubMode = when {
                    images.size >= 2 -> ExifEditSubMode.BATCH_SHIFT
                    else -> ExifEditSubMode.SINGLE_EDIT
                }
                val next = state.copy(
                    inputs = resolved,
                    isFromShareSheet = fromShareSheet,
                    overwriteOriginal = if (fromShareSheet) false else state.overwriteOriginal,
                    exifSubMode = nextSubMode,
                    exifDraft = singleDraft,
                    exifClearGpsRequested = false,
                    exifGpsError = null,
                    exifDateError = null,
                    batchShiftPreviews = recomputeBatchPreviews(images, state.batchShiftSpec),
                    trimStartMs = 0L,
                    trimEndMs = singleVideo?.durationMs ?: 0L,
                    bitrateRetryStep = 0,
                    summary = null,
                    statusMessage = if (resolved.isEmpty()) "No supported image, video, or audio files selected" else null,
                )
                recomputeOverwrite(next)
            }
        }
    }

    fun removeInput(uriString: String) {
        val remainingImages = _uiState.value.inputs.filterNot { it.uriString == uriString }.filter { it.kind == MediaKind.IMAGE }
        _uiState.update { state ->
            val updatedInputs = state.inputs.filterNot { it.uriString == uriString }
            val images = updatedInputs.filter { it.kind == MediaKind.IMAGE }
            val singleVideo = updatedInputs.singleOrNull()?.takeIf { it.kind == MediaKind.VIDEO && it.durationMs > 1_000L }
            val nextSubMode = if (images.size >= 2) ExifEditSubMode.BATCH_SHIFT else state.exifSubMode
            recomputeOverwrite(
                state.copy(
                    inputs = updatedInputs,
                    exifSubMode = nextSubMode,
                    exifDraft = if (images.size == 1) state.exifDraft else null,
                    exifClearGpsRequested = false,
                    exifGpsError = null,
                    exifDateError = null,
                    batchShiftPreviews = recomputeBatchPreviews(images, state.batchShiftSpec),
                    trimStartMs = 0L,
                    trimEndMs = singleVideo?.durationMs ?: 0L,
                ),
            )
        }
        if (remainingImages.size == 1) {
            val single = remainingImages.first()
            viewModelScope.launch {
                val draft = withContext(dispatchers.io) { exifEditorEngine.readEditableExif(single) }
                _uiState.update { current ->
                    if (current.singleImageForEdit?.uriString == single.uriString) {
                        current.copy(exifDraft = draft)
                    } else {
                        current
                    }
                }
            }
        }
    }

    fun setImageMode(mode: ImageOperationMode) {
        _uiState.update { state ->
            val nextSubMode = if (mode == ImageOperationMode.EDIT_SHIFT && state.imageInputs.size >= 2) {
                ExifEditSubMode.BATCH_SHIFT
            } else {
                state.exifSubMode
            }
            recomputeOverwrite(
                state.copy(
                    imageMode = mode,
                    exifSubMode = nextSubMode,
                    batchShiftPreviews = recomputeBatchPreviews(state.imageInputs, state.batchShiftSpec),
                ),
            )
        }
    }

    fun setExifSubMode(subMode: ExifEditSubMode) {
        _uiState.update { state ->
            val effective = if (state.imageInputs.size >= 2) ExifEditSubMode.BATCH_SHIFT else subMode
            state.copy(
                exifSubMode = effective,
                exifGpsError = null,
                exifDateError = null,
            )
        }
    }

    fun updateExifDraft(transform: (EditableExifSnapshot) -> EditableExifSnapshot) {
        _uiState.update { state ->
            val currentDraft = state.exifDraft ?: return@update state
            val updated = transform(currentDraft)
            val dateError = if (updated.dateTimeOriginal.isNotBlank() &&
                ExifDateMath.parseExifTimestamp(updated.dateTimeOriginal) == null
            ) {
                "Enter valid YYYY:MM:DD HH:MM:SS"
            } else {
                null
            }
            val gpsError = when (val gps = ExifDateMath.validateGpsInput(updated.latitudeText, updated.longitudeText)) {
                is GpsValidationResult.Invalid -> gps.message
                else -> null
            }
            val clearGps = if (updated.latitudeText != currentDraft.latitudeText || updated.longitudeText != currentDraft.longitudeText) {
                false
            } else {
                state.exifClearGpsRequested
            }
            state.copy(
                exifDraft = updated,
                exifClearGpsRequested = clearGps,
                exifDateError = dateError,
                exifGpsError = gpsError,
            )
        }
    }

    fun clearExifGps() {
        _uiState.update { state ->
            val currentDraft = state.exifDraft ?: return@update state
            state.copy(
                exifDraft = currentDraft.copy(
                    latitudeText = "",
                    longitudeText = "",
                    hasExistingGps = false,
                ),
                exifClearGpsRequested = true,
                exifGpsError = null,
                statusMessage = "GPS tags cleared in draft — save to apply",
            )
        }
    }

    fun updateBatchShiftSpec(transform: (ExifDateShiftSpec) -> ExifDateShiftSpec) {
        _uiState.update { state ->
            val updated = transform(state.batchShiftSpec)
            state.copy(
                batchShiftSpec = updated,
                batchShiftPreviews = recomputeBatchPreviews(state.imageInputs, updated),
            )
        }
    }

    fun setFixedBaseToNow() {
        val formattedNow = ExifDateMath.formatExifTimestamp(LocalDateTime.now())
        updateBatchShiftSpec { it.copy(mode = BatchDateMode.FIXED_BASE, fixedBaseTimestamp = formattedNow) }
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

    fun setMuteVideo(enabled: Boolean) {
        _uiState.update { it.copy(muteVideo = enabled) }
    }

    fun setTrimRange(startMs: Long, endMs: Long) {
        _uiState.update { state ->
            val video = state.singleVideoForTrim ?: return@update state
            val normalized = VideoTrimValidator.normalize(startMs, endMs, video.durationMs)
            state.copy(trimStartMs = normalized.startMs, trimEndMs = normalized.endMs)
        }
    }

    fun resetTrimRange() {
        _uiState.update { state ->
            val video = state.singleVideoForTrim ?: return@update state
            state.copy(trimStartMs = 0L, trimEndMs = video.durationMs)
        }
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
        if (snapshot.imageMode == ImageOperationMode.EDIT_SHIFT &&
            snapshot.hasImages &&
            snapshot.exifSubMode == ExifEditSubMode.SINGLE_EDIT &&
            snapshot.singleImageForEdit != null
        ) {
            val draft = snapshot.exifDraft
            if (draft != null) {
                val dateErr = if (draft.dateTimeOriginal.isNotBlank() &&
                    ExifDateMath.parseExifTimestamp(draft.dateTimeOriginal) == null
                ) {
                    "Enter valid YYYY:MM:DD HH:MM:SS"
                } else {
                    null
                }
                val gpsErr = if (snapshot.exifClearGpsRequested) {
                    null
                } else {
                    when (val gps = ExifDateMath.validateGpsInput(draft.latitudeText, draft.longitudeText)) {
                        is GpsValidationResult.Invalid -> gps.message
                        else -> null
                    }
                }
                if (dateErr != null || gpsErr != null) {
                    _uiState.update {
                        it.copy(
                            exifDateError = dateErr,
                            exifGpsError = gpsErr,
                            statusMessage = dateErr ?: gpsErr,
                        )
                    }
                    return
                }
            }
        }
        runConversion(snapshot)
    }

    private fun runConversion(snapshot: MediaUiState) {
        conversionJob?.cancel()
        conversionJob = viewModelScope.launch {
            val results = mutableListOf<MediaItemResult>()
            val outputPaths = mutableListOf<String>()
            val reservedPaths = mutableSetOf<String>()
            val total = snapshot.inputs.size
            val isExifEdit = snapshot.imageMode == ImageOperationMode.EDIT_SHIFT && snapshot.hasImages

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
                                if (snapshot.imageMode == ImageOperationMode.EDIT_SHIFT) {
                                    val allowOverwrite = snapshot.overwriteOriginal && snapshot.canOverwriteSelection
                                    if (snapshot.exifSubMode == ExifEditSubMode.SINGLE_EDIT &&
                                        snapshot.singleImageForEdit?.uriString == item.uriString &&
                                        snapshot.exifDraft != null
                                    ) {
                                        exifEditorEngine.applySingleEdit(
                                            item = item,
                                            draft = snapshot.exifDraft,
                                            clearGps = snapshot.exifClearGpsRequested,
                                            overwriteOriginal = allowOverwrite,
                                            reservedPaths = reservedPaths,
                                        )
                                    } else {
                                        val preview = snapshot.batchShiftPreviews.firstOrNull { it.uriString == item.uriString }
                                        val afterTs = preview?.afterTimestamp
                                        if (afterTs.isNullOrBlank()) {
                                            MediaItemResult(
                                                sourceName = item.displayName,
                                                outputPath = null,
                                                inputBytes = item.sizeBytes,
                                                outputBytes = 0L,
                                                errorMessage = preview?.warning ?: "Missing EXIF date for batch shift",
                                            )
                                        } else {
                                            exifEditorEngine.applyBatchDateShift(
                                                item = item,
                                                targetTimestamp = afterTs,
                                                overwriteOriginal = allowOverwrite,
                                                reservedPaths = reservedPaths,
                                            )
                                        }
                                    }
                                } else {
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
                        }
                        MediaKind.VIDEO, MediaKind.AUDIO -> {
                            if (snapshot.videoAudioPreset.isLosslessMetadataStrip) {
                                withContext(dispatchers.io) {
                                    imageProcessor.stripVideoMetadataLossless(
                                        item = item,
                                        overwriteOriginal = snapshot.overwriteOriginal && snapshot.canOverwriteSelection,
                                        reservedPaths = reservedPaths,
                                    )
                                }
                            } else {
                                val isSingleVideo = snapshot.inputs.size == 1 && item.kind == MediaKind.VIDEO
                                transformerEngine.transform(
                                    item = item,
                                    preset = snapshot.videoAudioPreset,
                                    resolutionCap = snapshot.videoResolutionCap,
                                    targetSizePreset = snapshot.videoTargetSizePreset,
                                    bitrateRetryStep = snapshot.bitrateRetryStep,
                                    muteVideo = snapshot.muteVideo,
                                    trimStartMs = if (isSingleVideo) snapshot.trimStartMs else 0L,
                                    trimEndMs = if (isSingleVideo) snapshot.trimEndMs else 0L,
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
                    }

                    results.add(result)
                    result.outputPath?.let { outputPaths.add(it) }
                }

                val localScanPaths = outputPaths.filterNot { it.startsWith("content://") }
                if (localScanPaths.isNotEmpty()) {
                    withContext(dispatchers.io) {
                        mediaScanHelper.scanPaths(localScanPaths)
                    }
                }

                val targetBytes = if (!snapshot.videoAudioPreset.isAudioOnly && !snapshot.videoAudioPreset.isLosslessMetadataStrip) {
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
                            isExifEdit = isExifEdit,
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
                    exifDraft = null,
                    exifClearGpsRequested = false,
                    exifGpsError = null,
                    exifDateError = null,
                    batchShiftPreviews = emptyList(),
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
        var lastModifiedMillis: Long? = null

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
            if (MediaPathPolicy.isSafDocumentUri(uriString)) {
                lastModifiedMillis = querySafLastModified(uri)
            }
        } else if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
            if (file != null && file.exists()) {
                displayName = file.name
                sizeBytes = file.length()
                lastModifiedMillis = file.lastModified().takeIf { it > 0L }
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
        if (lastModifiedMillis == null && writablePath != null) {
            lastModifiedMillis = File(writablePath).lastModified().takeIf { it > 0L }
        }
        val canSafWriteBack = if (
            uri.scheme == "content" &&
            kind == MediaKind.IMAGE &&
            MediaPathPolicy.isSafDocumentUri(uriString)
        ) {
            querySafSupportsWrite(uri)
        } else {
            false
        }
        val exif = when (kind) {
            MediaKind.IMAGE -> imageProcessor.inspectExif(uri)
            MediaKind.VIDEO, MediaKind.AUDIO -> imageProcessor.inspectContainerPrivacy(uri)
        }
        val exifDateOriginal = if (kind == MediaKind.IMAGE) {
            exifEditorEngine.readDateTimeOriginal(uri)
        } else {
            null
        }
        val durationMs = if (kind == MediaKind.VIDEO) probeVideoDurationMs(uri) else 0L

        return MediaInputItem(
            uriString = uriString,
            displayName = displayName,
            mimeType = mime,
            kind = kind,
            sizeBytes = sizeBytes,
            writableLocalPath = writablePath,
            canSafWriteBack = canSafWriteBack,
            exifSummary = exif,
            durationMs = durationMs,
            exifDateTimeOriginal = exifDateOriginal,
            lastModifiedMillis = lastModifiedMillis,
        )
    }

    private fun querySafLastModified(uri: android.net.Uri): Long? {
        return try {
            application.contentResolver.query(
                uri,
                arrayOf(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val idx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                if (idx < 0 || cursor.isNull(idx)) null else cursor.getLong(idx).takeIf { it > 0L }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun querySafSupportsWrite(uri: android.net.Uri): Boolean {
        return try {
            application.contentResolver.query(
                uri,
                arrayOf(android.provider.DocumentsContract.Document.COLUMN_FLAGS),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return false
                val idx = cursor.getColumnIndex(android.provider.DocumentsContract.Document.COLUMN_FLAGS)
                if (idx < 0 || cursor.isNull(idx)) return false
                val flags = cursor.getInt(idx)
                (flags and android.provider.DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun probeVideoDurationMs(uri: android.net.Uri): Long {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(application, uri)
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // Best-effort native retriever release.
            }
        }
    }

    private fun recomputeBatchPreviews(
        images: List<MediaInputItem>,
        spec: ExifDateShiftSpec,
    ): List<ShiftPreviewItem> {
        return images.map { item ->
            val result = ExifDateMath.computeShiftedTimestamp(
                originalExifDate = item.exifDateTimeOriginal,
                fileLastModifiedMillis = item.lastModifiedMillis,
                spec = spec,
            )
            ShiftPreviewItem(
                uriString = item.uriString,
                displayName = item.displayName,
                beforeTimestamp = result.beforeTimestamp,
                afterTimestamp = result.afterTimestamp,
                usedFallback = result.usedFallback,
                warning = result.warning,
            )
        }
    }

    private fun recomputeOverwrite(state: MediaUiState): MediaUiState {
        val eligibility = MediaPathPolicy.evaluateOverwriteEligibility(
            inputs = state.inputs,
            hasAllFilesAccess = StoragePermissionHelper.hasAllFilesAccess(),
            outputExtensionFor = { item ->
                when (item.kind) {
                    MediaKind.IMAGE -> MediaPathPolicy.targetExtensionForImage(item, state.imageMode, state.imageFormat)
                    MediaKind.VIDEO, MediaKind.AUDIO -> MediaPathPolicy.targetExtensionForVideo(item, state.videoAudioPreset)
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
        private val initialOpenExifEdit: Boolean = false,
        private val initialPresetHint: String? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val imageProcessor = ImageProcessor(application)
            return MediaViewModel(
                application = application,
                initialSharedUris = initialSharedUris,
                initialOpenExifEdit = initialOpenExifEdit,
                initialPresetHint = initialPresetHint,
                imageProcessor = imageProcessor,
                exifEditorEngine = ExifEditorEngine(application, imageProcessor),
                transformerEngine = MediaTransformerEngine(application),
                mediaScanHelper = mediaScanHelper,
                preferencesRepository = preferencesRepository,
                dispatchers = dispatchers,
            ) as T
        }
    }
}
