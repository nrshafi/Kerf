package io.github.nrshafi.kerf.tools.media

import androidx.exifinterface.media.ExifInterface
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

enum class BatchDateMode(val label: String) {
    SIGNED_OFFSET("Signed offset"),
    FIXED_BASE("Fixed date/time"),
}

enum class ExifOrientationOption(val exifValue: Int, val label: String) {
    NORMAL(ExifInterface.ORIENTATION_NORMAL, "Normal (0°)"),
    ROTATE_90(ExifInterface.ORIENTATION_ROTATE_90, "Rotate 90°"),
    ROTATE_180(ExifInterface.ORIENTATION_ROTATE_180, "Rotate 180°"),
    ROTATE_270(ExifInterface.ORIENTATION_ROTATE_270, "Rotate 270°"),
    FLIP_HORIZONTAL(ExifInterface.ORIENTATION_FLIP_HORIZONTAL, "Flip H"),
    FLIP_VERTICAL(ExifInterface.ORIENTATION_FLIP_VERTICAL, "Flip V"),
}

data class ExifDateShiftSpec(
    val mode: BatchDateMode = BatchDateMode.SIGNED_OFFSET,
    val isNegative: Boolean = false,
    val days: Int = 0,
    val hours: Int = 0,
    val minutes: Int = 0,
    val fixedBaseTimestamp: String = "",
    val useFileModifiedFallback: Boolean = false,
)

data class ShiftPreviewResult(
    val beforeTimestamp: String?,
    val afterTimestamp: String?,
    val usedFallback: Boolean = false,
    val warning: String? = null,
)

data class ShiftPreviewItem(
    val uriString: String,
    val displayName: String,
    val beforeTimestamp: String?,
    val afterTimestamp: String?,
    val usedFallback: Boolean = false,
    val warning: String? = null,
)

data class GpsCoordinate(
    val latitude: Double,
    val longitude: Double,
)

sealed interface GpsValidationResult {
    data object Cleared : GpsValidationResult
    data class Valid(val coord: GpsCoordinate) : GpsValidationResult
    data class Invalid(val message: String) : GpsValidationResult
}

object ExifDateMath {
    private val EXIF_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern(
        "uuuu:MM:dd HH:mm:ss",
        Locale.US,
    ).withResolverStyle(ResolverStyle.STRICT)

    private val DASH_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern(
        "uuuu-MM-dd HH:mm:ss",
        Locale.US,
    ).withResolverStyle(ResolverStyle.STRICT)

    private val EXIF_NO_SECONDS_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern(
        "uuuu:MM:dd HH:mm",
        Locale.US,
    ).withResolverStyle(ResolverStyle.STRICT)

    private val DASH_NO_SECONDS_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern(
        "uuuu-MM-dd HH:mm",
        Locale.US,
    ).withResolverStyle(ResolverStyle.STRICT)

    private val PARSE_FORMATTERS = listOf(
        EXIF_FORMATTER,
        DASH_FORMATTER,
        EXIF_NO_SECONDS_FORMATTER,
        DASH_NO_SECONDS_FORMATTER,
    )

    fun parseExifTimestamp(raw: String?): LocalDateTime? {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty()) return null
        for (formatter in PARSE_FORMATTERS) {
            try {
                return LocalDateTime.parse(cleaned, formatter)
            } catch (_: DateTimeParseException) {
                // Try next strict format variant.
            }
        }
        return null
    }

    fun formatExifTimestamp(dateTime: LocalDateTime): String = dateTime.format(EXIF_FORMATTER)

    fun computeShiftedTimestamp(
        originalExifDate: String?,
        fileLastModifiedMillis: Long?,
        spec: ExifDateShiftSpec,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ShiftPreviewResult {
        val parsedOriginal = parseExifTimestamp(originalExifDate)
        val beforeFormatted = parsedOriginal?.let(::formatExifTimestamp)

        return when (spec.mode) {
            BatchDateMode.FIXED_BASE -> {
                val base = parseExifTimestamp(spec.fixedBaseTimestamp)
                    ?: return ShiftPreviewResult(
                        beforeTimestamp = beforeFormatted,
                        afterTimestamp = null,
                        warning = "Enter valid YYYY:MM:DD HH:MM:SS",
                    )
                ShiftPreviewResult(
                    beforeTimestamp = beforeFormatted,
                    afterTimestamp = formatExifTimestamp(base),
                )
            }
            BatchDateMode.SIGNED_OFFSET -> {
                val usedFallback: Boolean
                val baseDateTime: LocalDateTime = when {
                    parsedOriginal != null -> {
                        usedFallback = false
                        parsedOriginal
                    }
                    spec.useFileModifiedFallback && fileLastModifiedMillis != null && fileLastModifiedMillis > 0L -> {
                        usedFallback = true
                        Instant.ofEpochMilli(fileLastModifiedMillis).atZone(zoneId).toLocalDateTime()
                    }
                    else -> {
                        return ShiftPreviewResult(
                            beforeTimestamp = null,
                            afterTimestamp = null,
                            warning = "No EXIF date",
                        )
                    }
                }
                val sign = if (spec.isNegative) -1L else 1L
                val safeDays = spec.days.toLong().coerceAtLeast(0L) * sign
                val safeHours = spec.hours.toLong().coerceAtLeast(0L) * sign
                val safeMinutes = spec.minutes.toLong().coerceAtLeast(0L) * sign
                val shifted = baseDateTime
                    .plusDays(safeDays)
                    .plusHours(safeHours)
                    .plusMinutes(safeMinutes)
                ShiftPreviewResult(
                    beforeTimestamp = beforeFormatted ?: formatExifTimestamp(baseDateTime),
                    afterTimestamp = formatExifTimestamp(shifted),
                    usedFallback = usedFallback,
                )
            }
        }
    }

    fun clampGpsCoordinates(lat: Double, lon: Double): GpsCoordinate {
        val safeLat = if (lat.isFinite()) lat.coerceIn(-90.0, 90.0) else 0.0
        val safeLon = if (lon.isFinite()) lon.coerceIn(-180.0, 180.0) else 0.0
        return GpsCoordinate(latitude = safeLat, longitude = safeLon)
    }

    fun validateGpsInput(latRaw: String, lonRaw: String): GpsValidationResult {
        val latTrim = latRaw.trim()
        val lonTrim = lonRaw.trim()
        if (latTrim.isEmpty() && lonTrim.isEmpty()) {
            return GpsValidationResult.Cleared
        }
        if (latTrim.isEmpty() || lonTrim.isEmpty()) {
            return GpsValidationResult.Invalid("Enter both latitude and longitude")
        }
        val lat = latTrim.toDoubleOrNull()
        val lon = lonTrim.toDoubleOrNull()
        if (lat == null || lon == null || !lat.isFinite() || !lon.isFinite()) {
            return GpsValidationResult.Invalid("Enter valid decimal coordinates")
        }
        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) {
            return GpsValidationResult.Invalid("Latitude must be -90..90 and longitude -180..180")
        }
        return GpsValidationResult.Valid(GpsCoordinate(latitude = lat, longitude = lon))
    }

    fun formatDecimalCoord(value: Double): String = String.format(Locale.US, "%.6f", value)
}
