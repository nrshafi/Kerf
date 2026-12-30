package io.github.nrshafi.kerf.tools.framegrab

import android.graphics.Bitmap

data class VideoProbeInfo(
    val uriString: String,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
)

data class GrabbedFrameResult(
    val outputPath: String,
    val timestampMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
)

data class FrameGrabUiState(
    val video: VideoProbeInfo? = null,
    val currentTimestampMs: Long = 0L,
    val previewBitmap: Bitmap? = null,
    val isLoadingVideo: Boolean = false,
    val isExporting: Boolean = false,
    val grabbedFrames: List<GrabbedFrameResult> = emptyList(),
    val errorMessage: String? = null,
    val statusMessage: String? = null,
)
