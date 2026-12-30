package io.github.nrshafi.kerf.tools.framegrab

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

class VideoFrameExtractor {
    fun probeVideo(context: Context, uri: Uri): VideoProbeInfo {
        val displayName = resolveDisplayName(context, uri)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()
                ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()
                ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull()
                ?: 0
            val swapped = rotation == 90 || rotation == 270
            return VideoProbeInfo(
                uriString = uri.toString(),
                displayName = displayName,
                durationMs = durationMs,
                width = if (swapped) rawH else rawW,
                height = if (swapped) rawW else rawH,
                rotationDegrees = rotation,
            )
        } finally {
            retriever.release()
        }
    }

    fun extractPreviewBitmap(
        context: Context,
        uri: Uri,
        timestampMs: Long,
        maxSidePx: Int = 960,
    ): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val timeUs = timestampMs.coerceAtLeast(0L) * 1_000L
            retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                maxSidePx,
                maxSidePx,
            ) ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }

    fun exportFullResPng(
        context: Context,
        uri: Uri,
        displayName: String,
        timestampMs: Long,
        outputDir: Path,
    ): GrabbedFrameResult {
        val retriever = MediaMetadataRetriever()
        val bitmap = try {
            retriever.setDataSource(context, uri)
            val timeUs = timestampMs.coerceAtLeast(0L) * 1_000L
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: throw IOException("Could not decode frame at ${VideoFrameTimeMath.formatTimestamp(timestampMs)}")
        } finally {
            retriever.release()
        }
        try {
            Files.createDirectories(outputDir)
            val fileName = VideoFrameTimeMath.buildOutputFileName(displayName, timestampMs)
            val target = SafeFileOps.resolveUniquePath(outputDir, fileName)
            Files.newOutputStream(target).use { out ->
                val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                if (!ok) throw IOException("Failed to encode PNG frame")
            }
            return GrabbedFrameResult(
                outputPath = target.toString(),
                timestampMs = timestampMs,
                width = bitmap.width,
                height = bitmap.height,
                sizeBytes = Files.size(target),
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "video.mp4"
    }
}
