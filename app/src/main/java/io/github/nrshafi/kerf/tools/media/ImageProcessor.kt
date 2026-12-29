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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Paths
import kotlin.math.max
import kotlin.math.roundToInt

class ImageProcessor(
    private val context: Context,
) {
    fun inspectExif(uri: Uri): ExifPrivacySummary {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                readCappedBytes(stream, MAX_INSPECT_BYTES)
            }
            if (bytes != null) {
                val report = LosslessMetadataScrubber.inspect(bytes)
                val exif = runCatching { ExifInterface(ByteArrayInputStream(bytes)) }.getOrNull()
                val hasGps = exif?.let { e -> ExifPrivacyCatalog.gpsTags.any { e.getAttribute(it) != null } } ?: false
                val hasDevice = exif?.let { e -> ExifPrivacyCatalog.deviceAndAuthorTags.any { e.getAttribute(it) != null } } ?: false
                val hasTimestamp = exif?.let { e -> ExifPrivacyCatalog.timestampTags.any { e.getAttribute(it) != null } } ?: false
                val count = exif?.let { e -> ExifPrivacyCatalog.allScrubbedTags.count { e.getAttribute(it) != null } } ?: 0
                ExifPrivacySummary(
                    hasGps = hasGps,
                    hasDeviceInfo = hasDevice,
                    hasTimestamp = hasTimestamp,
                    hasXmp = report.hasXmp,
                    hasIptc = report.hasIptc,
                    hasEmbeddedThumbnail = report.hasEmbeddedThumbnail,
                    hasCommentOrText = report.hasCommentOrText,
                    hasIccProfile = report.hasIccProfile,
                    hasTrailingData = report.hasTrailingData,
                    sensitiveTagCount = count,
                    metadataBytes = report.metadataBytes,
                )
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    ExifPrivacySummary(
                        hasGps = ExifPrivacyCatalog.gpsTags.any { exif.getAttribute(it) != null },
                        hasDeviceInfo = ExifPrivacyCatalog.deviceAndAuthorTags.any { exif.getAttribute(it) != null },
                        hasTimestamp = ExifPrivacyCatalog.timestampTags.any { exif.getAttribute(it) != null },
                        sensitiveTagCount = ExifPrivacyCatalog.allScrubbedTags.count { exif.getAttribute(it) != null },
                    )
                } ?: ExifPrivacySummary()
            }
        } catch (_: IOException) {
            ExifPrivacySummary()
        } catch (_: SecurityException) {
            ExifPrivacySummary()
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
                val effectiveQuality = if (mode == ImageOperationMode.STRIP_EXIF_ONLY) 95 else quality.coerceIn(10, 100)
                val effectiveResize = if (mode == ImageOperationMode.STRIP_EXIF_ONLY) ImageResizeCap.ORIGINAL else resizeCap
                reencodeCleanBitmap(uri, tempFile, targetFormat, effectiveQuality, effectiveResize)
            }

            if (!tempFile.exists() || tempFile.length() <= 0L) {
                throw IOException("Image processing produced an empty output file")
            }

            val finalPath = if (overwriteOriginal && !item.writableLocalPath.isNullOrBlank()) {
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

    private fun stripContainerLossless(uri: Uri, tempFile: File, stripIccProfile: Boolean): Boolean {
        val bytes = context.contentResolver.openInputStream(uri)?.use { src ->
            src.readBytes()
        } ?: throw IOException("Unable to open image stream")
        val format = LosslessMetadataScrubber.detectFormat(bytes)
        if (format == ImageContainerFormat.UNKNOWN) return false

        val result = tempFile.outputStream().use { dst ->
            LosslessMetadataScrubber.stripLossless(
                bytes = bytes,
                output = dst,
                stripIccProfile = stripIccProfile,
                preserveOrientation = true,
            )
        }
        return result is LosslessStripResult.Stripped
    }

    private fun readCappedBytes(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private companion object {
        const val MAX_INSPECT_BYTES = 24 * 1024 * 1024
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
}
