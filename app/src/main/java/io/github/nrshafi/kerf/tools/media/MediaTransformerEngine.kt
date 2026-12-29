package io.github.nrshafi.kerf.tools.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.muxer.Muxer
import androidx.media3.muxer.MuxerException
import androidx.media3.muxer.OggMuxer
import androidx.media3.muxer.SeekableMuxerOutput
import androidx.media3.muxer.WebmMuxer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.coroutines.resume

@OptIn(UnstableApi::class)
class MediaTransformerEngine(
    private val context: Context,
) {
    private data class VideoMetadata(
        val hasAudioTrack: Boolean,
        val durationMs: Long,
    )

    suspend fun transform(
        item: MediaInputItem,
        preset: VideoAudioPreset,
        resolutionCap: VideoResolutionCap,
        targetSizePreset: VideoTargetSizePreset = VideoTargetSizePreset.AUTO,
        bitrateRetryStep: Int = 0,
        muteVideo: Boolean = false,
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L,
        toneMapHdrToSdr: Boolean = true,
        overwriteOriginal: Boolean,
        reservedPaths: MutableSet<String>,
        onProgressPercent: (Int) -> Unit,
    ): MediaItemResult {
        val tempFile = withContext(Dispatchers.IO) {
            File.createTempFile("kerf_media_", ".${preset.extension}", context.cacheDir)
        }

        val exportError: String? = try {
            val uri = item.uriString.toUri()
            val metadata = if (!preset.isAudioOnly) {
                withContext(Dispatchers.IO) { probeVideoMetadata(uri) }
            } else {
                VideoMetadata(hasAudioTrack = true, durationMs = 0L)
            }
            runTransformerOnMain(
                uri = uri,
                tempOutputPath = tempFile.absolutePath,
                preset = preset,
                resolutionCap = resolutionCap,
                targetSizePreset = targetSizePreset,
                bitrateRetryStep = bitrateRetryStep,
                muteVideo = muteVideo,
                trimStartMs = trimStartMs,
                trimEndMs = trimEndMs,
                toneMapHdrToSdr = toneMapHdrToSdr,
                metadata = metadata,
                onProgressPercent = onProgressPercent,
            )
        } catch (ex: kotlinx.coroutines.CancellationException) {
            tempFile.delete()
            throw ex
        } catch (ex: Exception) {
            tempFile.delete()
            mapFriendlyError(errorCode = null, rawMessage = ex.message, preset = preset)
        }

        if (exportError != null) {
            tempFile.delete()
            return MediaItemResult(
                sourceName = item.displayName,
                outputPath = null,
                inputBytes = item.sizeBytes,
                outputBytes = 0L,
                errorMessage = exportError,
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                if (!tempFile.exists() || tempFile.length() <= 0L) {
                    tempFile.delete()
                    return@withContext MediaItemResult(
                        sourceName = item.displayName,
                        outputPath = null,
                        inputBytes = item.sizeBytes,
                        outputBytes = 0L,
                        errorMessage = "Media export produced an empty file",
                    )
                }
                val finalPath = if (overwriteOriginal && !item.writableLocalPath.isNullOrBlank()) {
                    val target = Paths.get(item.writableLocalPath)
                    SafeFileOps.moveWithFallback(tempFile.toPath(), target, allowOverwrite = true)
                    target.toAbsolutePath().normalize().toString()
                } else {
                    val outKind = if (preset.isAudioOnly) MediaKind.AUDIO else MediaKind.VIDEO
                    val target = MediaPathPolicy.resolveNonDestructiveOutput(
                        externalStorageRoot = Environment.getExternalStorageDirectory().toPath(),
                        kind = outKind,
                        sourceDisplayName = item.displayName,
                        targetExtension = preset.extension,
                        reservedPaths = reservedPaths,
                    )
                    target.parent?.let { Files.createDirectories(it) }
                    SafeFileOps.moveWithFallback(tempFile.toPath(), target, allowOverwrite = true)
                    target.toAbsolutePath().normalize().toString()
                }
                MediaItemResult(
                    sourceName = item.displayName,
                    outputPath = finalPath,
                    inputBytes = item.sizeBytes,
                    outputBytes = File(finalPath).length(),
                )
            } catch (ex: IOException) {
                tempFile.delete()
                MediaItemResult(
                    sourceName = item.displayName,
                    outputPath = null,
                    inputBytes = item.sizeBytes,
                    outputBytes = 0L,
                    errorMessage = ex.message ?: "Failed to save converted media",
                )
            }
        }
    }

    private fun probeVideoMetadata(uri: Uri): VideoMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
            VideoMetadata(hasAudioTrack = hasAudio, durationMs = durationMs)
        } catch (_: Exception) {
            VideoMetadata(hasAudioTrack = true, durationMs = 0L)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // Best-effort native retriever release.
            }
        }
    }

    private suspend fun runTransformerOnMain(
        uri: Uri,
        tempOutputPath: String,
        preset: VideoAudioPreset,
        resolutionCap: VideoResolutionCap,
        targetSizePreset: VideoTargetSizePreset,
        bitrateRetryStep: Int,
        muteVideo: Boolean,
        trimStartMs: Long,
        trimEndMs: Long,
        toneMapHdrToSdr: Boolean,
        metadata: VideoMetadata,
        onProgressPercent: (Int) -> Unit,
    ): String? = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { continuation ->
            val mainHandler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var finished = false
            var transformerRef: Transformer? = null

            val pollRunnable = object : Runnable {
                override fun run() {
                    if (finished) return
                    val active = transformerRef ?: return
                    val state = active.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgressPercent(progressHolder.progress.coerceIn(0, 100))
                    }
                    if (!finished && state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                        mainHandler.postDelayed(this, PROGRESS_POLL_INTERVAL_MS)
                    }
                }
            }

            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (finished) return
                    finished = true
                    mainHandler.removeCallbacks(pollRunnable)
                    onProgressPercent(100)
                    if (continuation.isActive) {
                        continuation.resume(null)
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    if (finished) return
                    finished = true
                    mainHandler.removeCallbacks(pollRunnable)
                    if (continuation.isActive) {
                        continuation.resume(
                            mapFriendlyError(
                                errorCode = exportException.errorCode,
                                rawMessage = exportException.message,
                                preset = preset,
                            ),
                        )
                    }
                }
            }

            val builder = Transformer.Builder(context).addListener(listener)
            when (preset) {
                VideoAudioPreset.STRIP_METADATA_ONLY -> {
                    throw IllegalArgumentException("STRIP_METADATA_ONLY must use lossless container scrubbing")
                }
                VideoAudioPreset.MP4_H264_AAC -> {
                    builder.setVideoMimeType(MimeTypes.VIDEO_H264)
                    builder.setAudioMimeType(MimeTypes.AUDIO_AAC)
                }
                VideoAudioPreset.MP4_HEVC_AAC -> {
                    builder.setVideoMimeType(MimeTypes.VIDEO_H265)
                    builder.setAudioMimeType(MimeTypes.AUDIO_AAC)
                }
                VideoAudioPreset.WEBM_VP9_OPUS -> {
                    builder.setVideoMimeType(MimeTypes.VIDEO_VP9)
                    builder.setAudioMimeType(MimeTypes.AUDIO_OPUS)
                    builder.setMuxerFactory(WebmMuxerFactory())
                }
                VideoAudioPreset.AUDIO_AAC_M4A -> {
                    builder.setAudioMimeType(MimeTypes.AUDIO_AAC)
                }
                VideoAudioPreset.AUDIO_OPUS_OGG -> {
                    builder.setAudioMimeType(MimeTypes.AUDIO_OPUS)
                    builder.setMuxerFactory(OggMuxerFactory())
                }
            }

            val normalizedTrim = if (!preset.isAudioOnly && metadata.durationMs > 0L && trimEndMs > 0L) {
                VideoTrimValidator.normalize(trimStartMs, trimEndMs, metadata.durationMs)
            } else {
                NormalizedTrimRange(0L, metadata.durationMs, false)
            }
            val effectiveDurationMs = if (normalizedTrim.durationMs > 0L) normalizedTrim.durationMs else metadata.durationMs
            val effectiveHasAudio = metadata.hasAudioTrack && !(muteVideo && !preset.isAudioOnly)

            val targetBytes = targetSizePreset.targetBytes
            val bitratePlan = if (!preset.isAudioOnly && targetBytes != null && effectiveDurationMs > 0L) {
                VideoBitrateCalculator.calculate(
                    targetBytes = targetBytes,
                    durationMs = effectiveDurationMs,
                    includeAudio = effectiveHasAudio,
                    retryStep = bitrateRetryStep,
                )
            } else {
                null
            }
            if (bitratePlan != null) {
                val encoderSettings = VideoEncoderSettings.Builder()
                    .setBitrate(bitratePlan.videoBitrateBps)
                    .build()
                val encoderFactory = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(encoderSettings)
                    .build()
                builder.setEncoderFactory(encoderFactory)
            }

            val effectiveMaxHeight = listOfNotNull(
                resolutionCap.maxHeightPx,
                bitratePlan?.recommendedMaxHeightPx,
            ).minOrNull()
            val videoEffects: List<Effect> = if (!preset.isAudioOnly && effectiveMaxHeight != null) {
                listOf(Presentation.createForHeight(effectiveMaxHeight))
            } else {
                emptyList()
            }

            val mediaItem = if (normalizedTrim.isTrimmed) {
                MediaItem.Builder()
                    .setUri(uri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(normalizedTrim.startMs)
                            .setEndPositionMs(normalizedTrim.endMs)
                            .build(),
                    )
                    .build()
            } else {
                MediaItem.fromUri(uri)
            }

            val editedItemBuilder = EditedMediaItem.Builder(mediaItem)
                .setEffects(Effects(emptyList(), videoEffects))
            if (preset.isAudioOnly) {
                editedItemBuilder.setRemoveVideo(true)
            } else if (muteVideo) {
                editedItemBuilder.setRemoveAudio(true)
            }
            val editedItem = editedItemBuilder.build()

            val transformer = builder.build()
            transformerRef = transformer

            continuation.invokeOnCancellation {
                mainHandler.post {
                    finished = true
                    mainHandler.removeCallbacks(pollRunnable)
                    transformer.cancel()
                }
            }

            if (!preset.isAudioOnly && toneMapHdrToSdr) {
                val sequence = if (effectiveHasAudio) {
                    EditedMediaItemSequence.withAudioAndVideoFrom(listOf(editedItem))
                } else {
                    EditedMediaItemSequence.withVideoFrom(listOf(editedItem))
                }
                val composition = Composition.Builder(sequence)
                    .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                    .build()
                transformer.start(composition, tempOutputPath)
            } else {
                transformer.start(editedItem, tempOutputPath)
            }
            mainHandler.postDelayed(pollRunnable, PROGRESS_POLL_INTERVAL_MS)
        }
    }

    private fun mapFriendlyError(
        errorCode: Int?,
        rawMessage: String?,
        preset: VideoAudioPreset,
    ): String {
        val isCodecOrMuxError = errorCode in CODEC_OR_MUX_ERROR_CODES ||
            rawMessage?.let { msg ->
                val lower = msg.lowercase()
                lower.contains("codec") || lower.contains("encoder") || lower.contains("mux") ||
                    lower.contains("vp9") || lower.contains("webm") || lower.contains("opus")
            } == true
        if (preset == VideoAudioPreset.WEBM_VP9_OPUS && isCodecOrMuxError) {
            return "Device encoder does not support WebM VP9; try MP4 H.264"
        }
        return rawMessage?.takeIf { it.isNotBlank() } ?: "Media conversion failed for ${preset.label}"
    }

    private class WebmMuxerFactory : Muxer.Factory {
        override fun create(path: String): Muxer {
            return try {
                WebmMuxer.Builder(SeekableMuxerOutput.of(path)).build()
            } catch (ex: IOException) {
                throw MuxerException("Failed to create WebM muxer", ex)
            }
        }

        override fun getSupportedSampleMimeTypes(trackType: Int): ImmutableList<String> = when (trackType) {
            C.TRACK_TYPE_VIDEO -> ImmutableList.of(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_VP8)
            C.TRACK_TYPE_AUDIO -> ImmutableList.of(MimeTypes.AUDIO_OPUS, MimeTypes.AUDIO_VORBIS)
            else -> ImmutableList.of()
        }
    }

    private class OggMuxerFactory : Muxer.Factory {
        override fun create(path: String): Muxer {
            val fos = try {
                FileOutputStream(path)
            } catch (ex: IOException) {
                throw MuxerException("Failed to create Ogg muxer", ex)
            }
            return try {
                OggMuxer.Builder(fos.channel).build()
            } catch (ex: Exception) {
                try {
                    fos.close()
                } catch (_: IOException) {
                    // Closing failed while propagating muxer creation error.
                }
                throw MuxerException("Failed to create Ogg muxer", ex)
            }
        }

        override fun getSupportedSampleMimeTypes(trackType: Int): ImmutableList<String> = when (trackType) {
            C.TRACK_TYPE_AUDIO -> ImmutableList.of(MimeTypes.AUDIO_OPUS)
            else -> ImmutableList.of()
        }
    }

    private companion object {
        const val PROGRESS_POLL_INTERVAL_MS = 250L
        val CODEC_OR_MUX_ERROR_CODES = setOf(
            ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
            ExportException.ERROR_CODE_ENCODING_FAILED,
            ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED,
            ExportException.ERROR_CODE_MUXING_FAILED,
        )
    }
}
