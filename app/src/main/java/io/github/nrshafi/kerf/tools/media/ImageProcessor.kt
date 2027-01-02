package io.github.nrshafi.kerf.tools.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.math.max
import kotlin.math.roundToInt

class ImageProcessor(
    private val context: Context,
) {
    fun inspectExif(uri: Uri): ExifPrivacySummary {
        return try {
            val report = context.contentResolver.openInputStream(uri)?.use { stream ->
                LosslessMetadataScrubber.inspect(stream)
            } ?: ContainerPrivacyReport(ImageContainerFormat.UNKNOWN)

            val exif = context.contentResolver.openInputStream(uri)?.use { stream ->
                runCatching { ExifInterface(stream) }.getOrNull()
            }
            val hasGps = exif?.let { e -> ExifPrivacyCatalog.gpsTags.any { e.getAttribute(it) != null } } ?: false
            val hasDevice = exif?.let { e -> ExifPrivacyCatalog.deviceAndAuthorTags.any { e.getAttribute(it) != null } } ?: false
            val hasTimestamp = exif?.let { e -> ExifPrivacyCatalog.timestampTags.any { e.getAttribute(it) != null } } ?: false
            val count = exif?.let { e -> ExifPrivacyCatalog.allScrubbedTags.count { e.getAttribute(it) != null } } ?: 0
            ExifPrivacySummary(
                hasGps = hasGps || report.hasLocation,
                hasDeviceInfo = hasDevice || report.hasDeviceInfo,
                hasTimestamp = hasTimestamp || report.hasTimestamp,
                hasXmp = report.hasXmp,
                hasIptc = report.hasIptc,
                hasEmbeddedThumbnail = report.hasEmbeddedThumbnail,
                hasCommentOrText = report.hasCommentOrText,
                hasIccProfile = report.hasIccProfile,
                hasTrailingData = report.hasTrailingData,
                sensitiveTagCount = count,
                metadataBytes = report.metadataBytes,
            )
        } catch (_: IOException) {
            ExifPrivacySummary()
        } catch (_: SecurityException) {
            ExifPrivacySummary()
        }
    }

    fun inspectContainerPrivacy(uri: Uri): ExifPrivacySummary? {
        return try {
            val report = context.contentResolver.openInputStream(uri)?.use { stream ->
                LosslessMetadataScrubber.inspect(stream)
            } ?: return null
            if (report.format != ImageContainerFormat.MP4 && report.format != ImageContainerFormat.HEIF) {
                return null
            }
            ExifPrivacySummary(
                hasGps = report.hasLocation,
                hasDeviceInfo = report.hasDeviceInfo,
                hasTimestamp = report.hasTimestamp,
                hasXmp = report.hasXmp,
                hasCommentOrText = report.hasCommentOrText,
                hasIccProfile = report.hasIccProfile,
                hasEmbeddedThumbnail = report.hasEmbeddedThumbnail,
                metadataBytes = report.metadataBytes,
            ).takeIf { it.hasAnyPrivacyMetadata }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    fun stripVideoMetadataLossless(
        item: MediaInputItem,
        overwriteOriginal: Boolean,
        reservedPaths: MutableSet<String>,
    ): MediaItemResult {
        val uri = item.uriString.toUri()
        val ext = MediaPathPolicy.targetExtensionForVideo(item, VideoAudioPreset.STRIP_METADATA_ONLY)
        val tempFile = File.createTempFile("kerf_iso_", ".$ext", context.cacheDir)
        try {
            val result = context.contentResolver.openInputStream(uri)?.use { src ->
                LosslessMetadataScrubber.stripLossless(
                    input = src,
                    outputFile = tempFile,
                    stripIccProfile = false,
                    preserveOrientation = true,
                )
            } ?: throw IOException("Unable to open media stream")
            if (result !is LosslessStripResult.Stripped) {
                tempFile.delete()
                return MediaItemResult(
                    sourceName = item.displayName,
                    outputPath = null,
                    inputBytes = item.sizeBytes,
                    outputBytes = 0L,
                    errorMessage = "Lossless metadata stripping supports MP4, MOV, M4V, 3GP, and M4A containers",
                )
            }
            if (!tempFile.exists() || tempFile.length() <= 0L) {
                throw IOException("Metadata strip produced an empty file")
            }

            val finalPath = if (
                overwriteOriginal &&
                StoragePermissionHelper.hasAllFilesAccess() &&
                !item.writableLocalPath.isNullOrBlank()
            ) {
                val target = Paths.get(item.writableLocalPath)
                SafeFileOps.moveWithFallback(
                    source = tempFile.toPath(),
                    destination = target,
                    allowOverwrite = true,
                )
                target.toAbsolutePath().normalize().toString()
            } else {
                val outKind = if (ext == "m4a") MediaKind.AUDIO else MediaKind.VIDEO
                val target = MediaPathPolicy.resolveNonDestructiveOutput(
                    externalStorageRoot = Environment.getExternalStorageDirectory().toPath(),
                    kind = outKind,
                    sourceDisplayName = item.displayName,
                    targetExtension = ext,
                    reservedPaths = reservedPaths,
                )
                target.parent?.let { Files.createDirectories(it) }
                SafeFileOps.moveWithFallback(
                    source = tempFile.toPath(),
                    destination = target,
                    allowOverwrite = true,
                )
                target.toAbsolutePath().normalize().toString()
            }
            return MediaItemResult(
                sourceName = item.displayName,
                outputPath = finalPath,
                inputBytes = item.sizeBytes,
                outputBytes = File(finalPath).length(),
            )
        } catch (ex: Exception) {
            tempFile.delete()
            return MediaItemResult(
                sourceName = item.displayName,
                outputPath = null,
                inputBytes = item.sizeBytes,
                outputBytes = 0L,
                errorMessage = ex.message ?: "Failed to strip container metadata",
            )
        }
    }

    fun processImage(
        item: MediaInputItem,
        mode: ImageOperationMode,
        outputFormat: ImageOutputFormat,
        quality: Int,
        resizeCap: ImageResizeCap,
        stripIccProfile: Boolean = false,
        overwriteOriginal: Boolean,
        reservedPaths: MutableSet<String>,
    ): MediaItemResult {
        val uri = item.uriString.toUri()
        val ext = MediaPathPolicy.targetExtensionForImage(item, mode, outputFormat)
        val tempFile = File.createTempFile("kerf_img_", ".$ext", context.cacheDir)
        try {
            var handledLosslessly = false
            if (mode == ImageOperationMode.STRIP_EXIF_ONLY) {
                handledLosslessly = stripContainerLossless(uri, tempFile, stripIccProfile)
            }

            var outputExt = ext
            if (!handledLosslessly) {
                val targetFormat = if (mode == ImageOperationMode.STRIP_EXIF_ONLY) {
                    when (ext) {
                        "png" -> ImageOutputFormat.PNG
                        "webp" -> ImageOutputFormat.WEBP_LOSSY
                        else -> ImageOutputFormat.JPEG
                    }
                } else {
                    outputFormat
                }
                if (mode == ImageOperationMode.STRIP_EXIF_ONLY && ext in setOf("heic", "heif", "avif")) {
                    outputExt = "jpg"
                }
                val effectiveQuality = if (mode == ImageOperationMode.STRIP_EXIF_ONLY) 95 else quality.coerceIn(10, 100)
                val effectiveResize = if (mode == ImageOperationMode.STRIP_EXIF_ONLY) ImageResizeCap.ORIGINAL else resizeCap
                reencodeCleanBitmap(uri, tempFile, targetFormat, effectiveQuality, effectiveResize)
            }

            if (!tempFile.exists() || tempFile.length() <= 0L) {
                throw IOException("Image processing produced an empty output file")
            }

            val allowOverwrite = overwriteOriginal && outputExt == ext
            val route = MediaPathPolicy.resolveWriteRoute(
                item = item,
                overwriteRequested = allowOverwrite,
                hasAllFilesAccess = StoragePermissionHelper.hasAllFilesAccess(),
            )
            if (route == MediaOutputWriteRoute.SAF_WRITE_BACK) {
                val writtenBytes = tryWriteBackViaSaf(uri, tempFile)
                if (writtenBytes != null) {
                    tempFile.delete()
                    return MediaItemResult(
                        sourceName = item.displayName,
                        outputPath = item.uriString,
                        inputBytes = item.sizeBytes,
                        outputBytes = writtenBytes,
                    )
                }
            }

            val finalPath = if (route == MediaOutputWriteRoute.LOCAL_OVERWRITE && !item.writableLocalPath.isNullOrBlank()) {
                val target = Paths.get(item.writableLocalPath)
                SafeFileOps.moveWithFallback(
                    source = tempFile.toPath(),
                    destination = target,
                    allowOverwrite = true,
                )
                target.toAbsolutePath().normalize().toString()
            } else {
                val target = MediaPathPolicy.resolveNonDestructiveOutput(
                    externalStorageRoot = Environment.getExternalStorageDirectory().toPath(),
                    kind = MediaKind.IMAGE,
                    sourceDisplayName = item.displayName,
                    targetExtension = outputExt,
                    reservedPaths = reservedPaths,
                )
                target.parent?.let { Files.createDirectories(it) }
                SafeFileOps.moveWithFallback(
                    source = tempFile.toPath(),
                    destination = target,
                    allowOverwrite = true,
                )
                target.toAbsolutePath().normalize().toString()
            }

            val outputBytes = File(finalPath).length()
            return MediaItemResult(
                sourceName = item.displayName,
                outputPath = finalPath,
                inputBytes = item.sizeBytes,
                outputBytes = outputBytes,
            )
        } catch (ex: Exception) {
            tempFile.delete()
            return MediaItemResult(
                sourceName = item.displayName,
                outputPath = null,
                inputBytes = item.sizeBytes,
                outputBytes = 0L,
                errorMessage = ex.message ?: "Failed to process image",
            )
        }
    }

    internal fun tryWriteBackViaSaf(uri: Uri, tempFile: File): Long? {
        val expectedBytes = tempFile.length()
        val outputStream = try {
            context.contentResolver.openOutputStream(uri, "wt")
        } catch (_: IllegalArgumentException) {
            try {
                context.contentResolver.openOutputStream(uri, "w")
            } catch (_: Exception) {
                null
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } ?: return null

        return try {
            var totalWritten = 0L
            outputStream.use { out ->
                FileInputStream(tempFile).use { input ->
                    val buffer = ByteArray(SAF_COPY_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        totalWritten += read.toLong()
                    }
                }
                out.flush()
            }
            if (totalWritten == expectedBytes) totalWritten else null
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun stripContainerLossless(uri: Uri, tempFile: File, stripIccProfile: Boolean): Boolean {
        val result = context.contentResolver.openInputStream(uri)?.use { src ->
            LosslessMetadataScrubber.stripLossless(
                input = src,
                outputFile = tempFile,
                stripIccProfile = stripIccProfile,
                preserveOrientation = true,
            )
        } ?: throw IOException("Unable to open image stream")
        return result is LosslessStripResult.Stripped
    }

    private fun reencodeCleanBitmap(
        uri: Uri,
        tempFile: File,
        format: ImageOutputFormat,
        quality: Int,
        resizeCap: ImageResizeCap,
    ) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val cap = resizeCap.maxEdgePx
            if (cap != null) {
                val width = info.size.width
                val height = info.size.height
                val longest = max(width, height)
                if (longest > cap && longest > 0) {
                    val scale = cap.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (width * scale).roundToInt().coerceAtLeast(1),
                        (height * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        }
        try {
            val compressFormat = resolveCompressFormat(format)
            tempFile.outputStream().use { out ->
                val ok = bitmap.compress(compressFormat, quality, out)
                out.flush()
                if (!ok) throw IOException("Bitmap encoder rejected output format ${format.label}")
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun resolveCompressFormat(format: ImageOutputFormat): Bitmap.CompressFormat = when (format) {
        ImageOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
        ImageOutputFormat.PNG -> Bitmap.CompressFormat.PNG
        ImageOutputFormat.WEBP_LOSSY -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }
        ImageOutputFormat.WEBP_LOSSLESS -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSLESS
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }
    }

    private companion object {
        const val SAF_COPY_BUFFER_BYTES = 16 * 1024
    }
}
