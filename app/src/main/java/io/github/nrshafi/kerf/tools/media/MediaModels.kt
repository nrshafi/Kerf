package io.github.nrshafi.kerf.tools.media

enum class MediaKind {
    IMAGE,
    VIDEO,
    AUDIO,
}

enum class ImageOperationMode(val label: String) {
    STRIP_EXIF_ONLY("Strip EXIF only"),
    CONVERT_COMPRESS("Convert & compress"),
    EDIT_SHIFT("Edit / Shift"),
}

enum class ExifEditSubMode(val label: String) {
    SINGLE_EDIT("Edit tags"),
    BATCH_SHIFT("Batch date shift"),
}

enum class ImageOutputFormat(val label: String, val extension: String) {
    JPEG("JPEG", "jpg"),
    WEBP_LOSSY("WebP lossy", "webp"),
    WEBP_LOSSLESS("WebP lossless", "webp"),
    PNG("PNG", "png"),
}

enum class ImageResizeCap(val label: String, val maxEdgePx: Int?) {
    ORIGINAL("Original", null),
    PX_2048("2048 px", 2048),
    PX_1440("1440 px", 1440),
    PX_1080("1080 px", 1080),
}

enum class VideoAudioPreset(
    val label: String,
    val extension: String,
    val isAudioOnly: Boolean,
    val isLosslessMetadataStrip: Boolean = false,
) {
    STRIP_METADATA_ONLY("Strip metadata (lossless)", "mp4", false, true),
    MP4_H264_AAC("MP4 (H.264 + AAC)", "mp4", false),
    MP4_HEVC_AAC("MP4 (HEVC + AAC)", "mp4", false),
    WEBM_VP9_OPUS("WebM (VP9 + Opus)", "webm", false),
    AUDIO_AAC_M4A("Audio: AAC (.m4a)", "m4a", true),
    AUDIO_OPUS_OGG("Audio: Opus (.ogg)", "ogg", true),
}

enum class VideoResolutionCap(val label: String, val maxHeightPx: Int?) {
    ORIGINAL("Original", null),
    P1080("1080p", 1080),
    P720("720p", 720),
}

data class ExifPrivacySummary(
    val hasGps: Boolean = false,
    val hasDeviceInfo: Boolean = false,
    val hasTimestamp: Boolean = false,
    val hasXmp: Boolean = false,
    val hasIptc: Boolean = false,
    val hasEmbeddedThumbnail: Boolean = false,
    val hasCommentOrText: Boolean = false,
    val hasIccProfile: Boolean = false,
    val hasTrailingData: Boolean = false,
    val sensitiveTagCount: Int = 0,
    val metadataBytes: Long = 0L,
) {
    val hasAnyPrivacyMetadata: Boolean
        get() = sensitiveTagCount > 0 ||
            hasGps ||
            hasDeviceInfo ||
            hasTimestamp ||
            hasXmp ||
            hasIptc ||
            hasEmbeddedThumbnail ||
            hasCommentOrText ||
            hasTrailingData ||
            hasIccProfile
}

data class MediaInputItem(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val kind: MediaKind,
    val sizeBytes: Long,
    val writableLocalPath: String? = null,
    val canSafWriteBack: Boolean = false,
    val exifSummary: ExifPrivacySummary? = null,
    val durationMs: Long = 0L,
    val exifDateTimeOriginal: String? = null,
    val lastModifiedMillis: Long? = null,
)

data class MediaItemResult(
    val sourceName: String,
    val outputPath: String?,
    val inputBytes: Long,
    val outputBytes: Long,
    val errorMessage: String? = null,
) {
    val succeeded: Boolean get() = outputPath != null && errorMessage == null
}

data class BatchConversionSummary(
    val results: List<MediaItemResult>,
    val outputUrisOrPaths: List<String>,
    val targetSizeBytes: Long? = null,
    val canRetrySmaller: Boolean = false,
    val isExifEdit: Boolean = false,
) {
    val succeededCount: Int get() = results.count { it.succeeded }
    val failedCount: Int get() = results.count { !it.succeeded }
    val totalInputBytes: Long get() = results.filter { it.succeeded }.sumOf { it.inputBytes }
    val totalOutputBytes: Long get() = results.filter { it.succeeded }.sumOf { it.outputBytes }
}

data class MediaConversionProgress(
    val currentIndex: Int,
    val totalCount: Int,
    val currentFileName: String,
    val percent: Int,
)

data class MediaUiState(
    val inputs: List<MediaInputItem> = emptyList(),
    val isFromShareSheet: Boolean = false,
    val hasMediaReadPermission: Boolean = true,
    val imageMode: ImageOperationMode = ImageOperationMode.STRIP_EXIF_ONLY,
    val imageFormat: ImageOutputFormat = ImageOutputFormat.JPEG,
    val imageQuality: Int = 85,
    val imageResizeCap: ImageResizeCap = ImageResizeCap.ORIGINAL,
    val stripIccProfile: Boolean = false,
    val exifSubMode: ExifEditSubMode = ExifEditSubMode.SINGLE_EDIT,
    val exifDraft: EditableExifSnapshot? = null,
    val exifClearGpsRequested: Boolean = false,
    val exifGpsError: String? = null,
    val exifDateError: String? = null,
    val batchShiftSpec: ExifDateShiftSpec = ExifDateShiftSpec(),
    val batchShiftPreviews: List<ShiftPreviewItem> = emptyList(),
    val videoAudioPreset: VideoAudioPreset = VideoAudioPreset.MP4_H264_AAC,
    val videoResolutionCap: VideoResolutionCap = VideoResolutionCap.ORIGINAL,
    val videoTargetSizePreset: VideoTargetSizePreset = VideoTargetSizePreset.AUTO,
    val bitrateRetryStep: Int = 0,
    val muteVideo: Boolean = false,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val toneMapHdrToSdr: Boolean = true,
    val overwriteOriginal: Boolean = false,
    val canOverwriteSelection: Boolean = false,
    val overwriteDisabledReason: String? = null,
    val progress: MediaConversionProgress? = null,
    val summary: BatchConversionSummary? = null,
    val statusMessage: String? = null,
) {
    val hasImages: Boolean get() = inputs.any { it.kind == MediaKind.IMAGE }
    val imageInputs: List<MediaInputItem> get() = inputs.filter { it.kind == MediaKind.IMAGE }
    val singleImageForEdit: MediaInputItem? get() = imageInputs.singleOrNull()
    val hasVideoOrAudio: Boolean get() = inputs.any { it.kind == MediaKind.VIDEO || it.kind == MediaKind.AUDIO }
    val singleVideoForTrim: MediaInputItem?
        get() = inputs.singleOrNull()?.takeIf { it.kind == MediaKind.VIDEO && it.durationMs > 1_000L }
    val isProcessing: Boolean get() = progress != null
    val totalSensitiveTags: Int get() = inputs.sumOf { it.exifSummary?.sensitiveTagCount ?: 0 }
    val hasAnyPrivacyMetadata: Boolean get() = inputs.any { it.exifSummary?.hasAnyPrivacyMetadata == true }
}
