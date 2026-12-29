package io.github.nrshafi.kerf.tools.media

import android.content.Context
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
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import kotlin.coroutines.resume

@OptIn(UnstableApi::class)
class MediaTransformerEngine(
    private val context: Context,
) {
    suspend fun transform(
        item: MediaInputItem,
        preset: VideoAudioPreset,
        resolutionCap: VideoResolutionCap,
        overwriteOriginal: Boolean,
        reservedPaths: MutableSet<String>,
        onProgressPercent: (Int) -> Unit,
    ): MediaItemResult {
        val tempFile = withContext(Dispatchers.IO) {
            File.createTempFile("kerf_media_", ".${preset.extension}", context.cacheDir)
        }

        val exportError: String? = try {
            runTransformerOnMain(
                uri = item.uriString.toUri(),
                tempOutputPath = tempFile.absolutePath,
                preset = preset,
                resolutionCap = resolutionCap,
                onProgressPercent = onProgressPercent,
            )
        } catch (ex: kotlinx.coroutines.CancellationException) {
            tempFile.delete()
            throw ex
        } catch (ex: Exception) {
            tempFile.delete()
            mapFriendlyError(ex.message, preset)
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
                    Files.move(tempFile.toPath(), target, StandardCopyOption.REPLACE_EXISTING)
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
                    Files.move(tempFile.toPath(), target, StandardCopyOption.REPLACE_EXISTING)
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

    private suspend fun runTransformerOnMain(
        uri: Uri,
        tempOutputPath: String,
        preset: VideoAudioPreset,
        resolutionCap: VideoResolutionCap,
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
                        continuation.resume(mapFriendlyError(exportException.message, preset))
                    }
                }
            }

            val builder = Transformer.Builder(context).addListener(listener)
            when (preset) {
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

            val videoEffects: List<Effect> = if (!preset.isAudioOnly && resolutionCap.maxHeightPx != null) {
                listOf(Presentation.createForHeight(resolutionCap.maxHeightPx))
            } else {
                emptyList()
            }

            val editedItemBuilder = EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setEffects(Effects(emptyList(), videoEffects))
            if (preset.isAudioOnly) {
                editedItemBuilder.setRemoveVideo(true)
            }

            val transformer = builder.build()
            transformerRef = transformer

            continuation.invokeOnCancellation {
                mainHandler.post {
                    finished = true
                    mainHandler.removeCallbacks(pollRunnable)
                    transformer.cancel()
                }
            }

            transformer.start(editedItemBuilder.build(), tempOutputPath)
            mainHandler.postDelayed(pollRunnable, PROGRESS_POLL_INTERVAL_MS)
        }
    }

    private fun mapFriendlyError(rawMessage: String?, preset: VideoAudioPreset): String {
        if (preset == VideoAudioPreset.WEBM_VP9_OPUS) {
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
            return try {
                OggMuxer.Builder(FileOutputStream(path).channel).build()
            } catch (ex: IOException) {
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
    }
}
