package io.github.nrshafi.kerf.tools.media

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.core.net.toUri
import androidx.exifinterface.media.ExifInterface
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Paths
import java.util.Locale

data class EditableExifSnapshot(
    val dateTimeOriginal: String = "",
    val make: String = "",
    val model: String = "",
    val artist: String = "",
    val copyright: String = "",
    val userComment: String = "",
    val software: String = "",
    val orientation: Int = ExifInterface.ORIENTATION_NORMAL,
    val latitudeText: String = "",
    val longitudeText: String = "",
    val hasExistingGps: Boolean = false,
    val fileLastModifiedMillis: Long? = null,
    val isFormatWritable: Boolean = true,
)

class ExifEditorEngine(
    private val context: Context,
    private val imageProcessor: ImageProcessor,
) {
    fun readEditableExif(item: MediaInputItem): EditableExifSnapshot {
        val uri = item.uriString.toUri()
        val ext = item.displayName.substringAfterLast('.', "").lowercase(Locale.US)
        val writable = ext in WRITABLE_EXIF_EXTENSIONS
        return try {
            val exif = context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream)
            } ?: return EditableExifSnapshot(
                fileLastModifiedMillis = item.lastModifiedMillis,
                isFormatWritable = writable,
            )
            val latLong = exif.latLong
            EditableExifSnapshot(
                dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL).orEmpty(),
                make = exif.getAttribute(ExifInterface.TAG_MAKE).orEmpty(),
                model = exif.getAttribute(ExifInterface.TAG_MODEL).orEmpty(),
                artist = exif.getAttribute(ExifInterface.TAG_ARTIST).orEmpty(),
                copyright = exif.getAttribute(ExifInterface.TAG_COPYRIGHT).orEmpty(),
                userComment = exif.getAttribute(ExifInterface.TAG_USER_COMMENT).orEmpty(),
                software = exif.getAttribute(ExifInterface.TAG_SOFTWARE).orEmpty(),
                orientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                ),
                latitudeText = latLong?.getOrNull(0)?.let(ExifDateMath::formatDecimalCoord).orEmpty(),
                longitudeText = latLong?.getOrNull(1)?.let(ExifDateMath::formatDecimalCoord).orEmpty(),
                hasExistingGps = latLong != null || ExifPrivacyCatalog.gpsTags.any { exif.getAttribute(it) != null },
                fileLastModifiedMillis = item.lastModifiedMillis,
                isFormatWritable = writable,
            )
        } catch (_: IOException) {
            EditableExifSnapshot(
                fileLastModifiedMillis = item.lastModifiedMillis,
                isFormatWritable = writable,
            )
        } catch (_: SecurityException) {
            EditableExifSnapshot(
                fileLastModifiedMillis = item.lastModifiedMillis,
                isFormatWritable = writable,
            )
        }
    }

    fun readDateTimeOriginal(uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun applySingleEdit(
        item: MediaInputItem,
        draft: EditableExifSnapshot,
        clearGps: Boolean,
        overwriteOriginal: Boolean,
        reservedPaths: MutableSet<String>,
    ): MediaItemResult {
        val ext = normalizedExt(item)
        if (ext !in WRITABLE_EXIF_EXTENSIONS) {
            return MediaItemResult(
                sourceName = item.displayName,
                outputPath = null,
                inputBytes = item.sizeBytes,
                outputBytes = 0L,
                errorMessage = "EXIF writing supports JPEG, PNG, and WebP images",
            )
        }
        return editWithTempCopy(
            item = item,
            ext = ext,
            overwriteOriginal = overwriteOriginal,
            reservedPaths = reservedPaths,
        ) { exif ->
            val trimmedDate = draft.dateTimeOriginal.trim()
            if (trimmedDate.isEmpty()) {
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, null)
            } else {
                val parsed = ExifDateMath.parseExifTimestamp(trimmedDate)
                    ?: throw IllegalArgumentException("Enter valid YYYY:MM:DD HH:MM:SS")
                val formatted = ExifDateMath.formatExifTimestamp(parsed)
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, formatted)
                exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, formatted)
                exif.setAttribute(ExifInterface.TAG_DATETIME, formatted)
            }
            setOrClear(exif, ExifInterface.TAG_MAKE, draft.make)
            setOrClear(exif, ExifInterface.TAG_MODEL, draft.model)
            setOrClear(exif, ExifInterface.TAG_ARTIST, draft.artist)
            setOrClear(exif, ExifInterface.TAG_COPYRIGHT, draft.copyright)
            setOrClear(exif, ExifInterface.TAG_USER_COMMENT, draft.userComment)
            setOrClear(exif, ExifInterface.TAG_SOFTWARE, draft.software)
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, draft.orientation.toString())

            if (clearGps) {
                clearAllGpsTags(exif)
            } else {
                when (val gps = ExifDateMath.validateGpsInput(draft.latitudeText, draft.longitudeText)) {
                    is GpsValidationResult.Cleared -> clearAllGpsTags(exif)
                    is GpsValidationResult.Valid -> {
                        val clamped = ExifDateMath.clampGpsCoordinates(gps.coord.latitude, gps.coord.longitude)
                        exif.setLatLong(clamped.latitude, clamped.longitude)
                    }
                    is GpsValidationResult.Invalid -> throw IllegalArgumentException(gps.message)
                }
            }
        }
    }

    fun applyBatchDateShift(
        item: MediaInputItem,
        targetTimestamp: String,
        overwriteOriginal: Boolean,
        reservedPaths: MutableSet<String>,
    ): MediaItemResult {
        val ext = normalizedExt(item)
        if (ext !in WRITABLE_EXIF_EXTENSIONS) {
            return MediaItemResult(
                sourceName = item.displayName,
                outputPath = null,
                inputBytes = item.sizeBytes,
                outputBytes = 0L,
                errorMessage = "EXIF writing supports JPEG, PNG, and WebP images",
            )
        }
        val parsed = ExifDateMath.parseExifTimestamp(targetTimestamp)
            ?: return MediaItemResult(
                sourceName = item.displayName,
                outputPath = null,
                inputBytes = item.sizeBytes,
                outputBytes = 0L,
                errorMessage = "Invalid target date/time: $targetTimestamp",
            )
        val formatted = ExifDateMath.formatExifTimestamp(parsed)
        return editWithTempCopy(
            item = item,
            ext = ext,
            overwriteOriginal = overwriteOriginal,
            reservedPaths = reservedPaths,
        ) { exif ->
            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, formatted)
            exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, formatted)
            exif.setAttribute(ExifInterface.TAG_DATETIME, formatted)
        }
    }

    private fun editWithTempCopy(
        item: MediaInputItem,
        ext: String,
        overwriteOriginal: Boolean,
        reservedPaths: MutableSet<String>,
        mutate: (ExifInterface) -> Unit,
    ): MediaItemResult {
        val uri = item.uriString.toUri()
        val tempFile = File.createTempFile("kerf_exif_", ".$ext", context.cacheDir)
        try {
            copyUriToTempFile(uri, tempFile)
            val exif = ExifInterface(tempFile.absolutePath)
            mutate(exif)
            try {
                exif.saveAttributes()
            } catch (_: IOException) {
                throw IOException("EXIF writing supports JPEG, PNG, and WebP images")
            }
            if (!tempFile.exists() || tempFile.length() <= 0L) {
                throw IOException("EXIF edit produced an empty file")
            }

            val route = MediaPathPolicy.resolveWriteRoute(
                item = item,
                overwriteRequested = overwriteOriginal,
                hasAllFilesAccess = StoragePermissionHelper.hasAllFilesAccess(),
            )
            if (route == MediaOutputWriteRoute.SAF_WRITE_BACK) {
                val writtenBytes = imageProcessor.tryWriteBackViaSaf(uri, tempFile)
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
                errorMessage = ex.message ?: "Failed to update EXIF metadata",
            )
        }
    }

    private fun copyUriToTempFile(uri: Uri, target: File) {
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        } ?: throw IOException("Unable to open image stream")
    }

    private fun setOrClear(exif: ExifInterface, tag: String, rawValue: String) {
        val trimmed = rawValue.trim()
        exif.setAttribute(tag, trimmed.ifEmpty { null })
    }

    private fun clearAllGpsTags(exif: ExifInterface) {
        for (tag in ExifPrivacyCatalog.gpsTags) {
            exif.setAttribute(tag, null)
        }
    }

    private fun normalizedExt(item: MediaInputItem): String {
        val ext = item.displayName.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "jpeg" -> "jpg"
            else -> ext.ifBlank { "jpg" }
        }
    }

    private companion object {
        val WRITABLE_EXIF_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
        const val COPY_BUFFER_BYTES = 16 * 1024
    }
}
