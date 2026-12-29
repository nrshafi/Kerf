package io.github.nrshafi.kerf.tools.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import kotlin.math.max
import kotlin.math.roundToInt

class ImageProcessor(
    private val context: Context,
) {
    fun inspectExif(uri: Uri): ExifPrivacySummary {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val hasGps = ExifPrivacyCatalog.gpsTags.any { exif.getAttribute(it) != null }
                val hasDevice = ExifPrivacyCatalog.deviceAndAuthorTags.any { exif.getAttribute(it) != null }
                val hasTimestamp = ExifPrivacyCatalog.timestampTags.any { exif.getAttribute(it) != null }
                val count = ExifPrivacyCatalog.allScrubbedTags.count { exif.getAttribute(it) != null }
                ExifPrivacySummary(
                    hasGps = hasGps,
                    hasDeviceInfo = hasDevice,
                    hasTimestamp = hasTimestamp,
                    sensitiveTagCount = count,
                )
            } ?: ExifPrivacySummary()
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
        overwriteOriginal: Boolean,
        reservedPaths: MutableSet<String>,
    ): MediaItemResult {
        val uri = item.uriString.toUri()
        val ext = MediaPathPolicy.targetExtensionForImage(item, mode, outputFormat)
        val tempFile = File.createTempFile("kerf_img_", ".$ext", context.cacheDir)
        try {
            val isJpegSource = item.mimeType.equals("image/jpeg", ignoreCase = true) ||
                item.displayName.endsWith(".jpg", ignoreCase = true) ||
                item.displayName.endsWith(".jpeg", ignoreCase = true)

            if (mode == ImageOperationMode.STRIP_EXIF_ONLY && isJpegSource) {
                stripJpegExifLossless(uri, tempFile)
            } else {
                val targetFormat = if (mode == ImageOperationMode.STRIP_EXIF_ONLY) {
                    when (ext) {
                        "png" -> ImageOutputFormat.PNG
                        "webp" -> ImageOutputFormat.WEBP_LOSSLESS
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
                Files.move(
                    tempFile.toPath(),
                    target,
                    StandardCopyOption.REPLACE_EXISTING,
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
                Files.move(tempFile.toPath(), target, StandardCopyOption.REPLACE_EXISTING)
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

    private fun stripJpegExifLossless(uri: Uri, tempFile: File) {
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open image stream")
        inputStream.use { src ->
            tempFile.outputStream().use { dst ->
                src.copyTo(dst)
                dst.flush()
            }
        }
        val exif = ExifInterface(tempFile.absolutePath)
        val preservedOrientation = exif.getAttribute(ExifInterface.TAG_ORIENTATION)
        for (tag in ExifPrivacyCatalog.allScrubbedTags) {
            exif.setAttribute(tag, null)
        }
        if (preservedOrientation != null) {
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, preservedOrientation)
        }
        exif.saveAttributes()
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
