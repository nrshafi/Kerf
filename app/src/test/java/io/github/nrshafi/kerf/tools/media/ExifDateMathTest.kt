package io.github.nrshafi.kerf.tools.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

class ExifDateMathTest {
    @Test
    fun parsesStrictExifAndDashTimestampsAndRejectsInvalidDates() {
        assertEquals(
            LocalDateTime.of(2024, 2, 29, 23, 59, 58),
            ExifDateMath.parseExifTimestamp("2024:02:29 23:59:58"),
        )
        assertEquals(
            LocalDateTime.of(2025, 12, 31, 8, 5, 0),
            ExifDateMath.parseExifTimestamp("2025-12-31 08:05"),
        )
        assertEquals(
            LocalDateTime.of(2026, 1, 15, 12, 30, 45),
            ExifDateMath.parseExifTimestamp(" 2026:01:15 12:30:45 "),
        )
        // 2023 is not a leap year; strict resolver must reject Feb 29.
        assertNull(ExifDateMath.parseExifTimestamp("2023:02:29 10:00:00"))
        assertNull(ExifDateMath.parseExifTimestamp("2025:13:01 10:00:00"))
        assertNull(ExifDateMath.parseExifTimestamp("not-a-date"))
        assertNull(ExifDateMath.parseExifTimestamp(""))
        assertNull(ExifDateMath.parseExifTimestamp(null))
    }

    @Test
    fun shiftsPositiveAndNegativeAcrossLeapYearAndYearRollovers() {
        val forwardLeap = ExifDateMath.computeShiftedTimestamp(
            originalExifDate = "2024:02:28 23:30:00",
            fileLastModifiedMillis = null,
            spec = ExifDateShiftSpec(
                mode = BatchDateMode.SIGNED_OFFSET,
                isNegative = false,
                days = 0,
                hours = 1,
                minutes = 0,
            ),
        )
        assertEquals("2024:02:28 23:30:00", forwardLeap.beforeTimestamp)
        assertEquals("2024:02:29 00:30:00", forwardLeap.afterTimestamp)

        val forwardNonLeap = ExifDateMath.computeShiftedTimestamp(
            originalExifDate = "2023:02:28 23:30:00",
            fileLastModifiedMillis = null,
            spec = ExifDateShiftSpec(
                mode = BatchDateMode.SIGNED_OFFSET,
                isNegative = false,
                days = 0,
                hours = 1,
                minutes = 0,
            ),
        )
        assertEquals("2023:03:01 00:30:00", forwardNonLeap.afterTimestamp)

        val backwardYear = ExifDateMath.computeShiftedTimestamp(
            originalExifDate = "2026:01:01 00:15:00",
            fileLastModifiedMillis = null,
            spec = ExifDateShiftSpec(
                mode = BatchDateMode.SIGNED_OFFSET,
                isNegative = true,
                days = 0,
                hours = 0,
                minutes = 30,
            ),
        )
        assertEquals("2025:12:31 23:45:00", backwardYear.afterTimestamp)

        val forwardDays = ExifDateMath.computeShiftedTimestamp(
            originalExifDate = "2025:12:30 10:00:00",
            fileLastModifiedMillis = null,
            spec = ExifDateShiftSpec(
                mode = BatchDateMode.SIGNED_OFFSET,
                isNegative = false,
                days = 3,
                hours = 2,
                minutes = 15,
            ),
        )
        assertEquals("2026:01:02 12:15:00", forwardDays.afterTimestamp)
    }

    @Test
    fun handlesMissingDatesWithOptionalFileModifiedFallback() {
        val mtimeMillis = Instant.parse("2026-06-15T14:20:00Z").toEpochMilli()
        val noFallback = ExifDateMath.computeShiftedTimestamp(
            originalExifDate = null,
            fileLastModifiedMillis = mtimeMillis,
            spec = ExifDateShiftSpec(
                mode = BatchDateMode.SIGNED_OFFSET,
                days = 1,
                useFileModifiedFallback = false,
            ),
            zoneId = ZoneOffset.UTC,
        )
        assertNull(noFallback.afterTimestamp)
        assertNotNull(noFallback.warning)

        val withFallback = ExifDateMath.computeShiftedTimestamp(
            originalExifDate = "",
            fileLastModifiedMillis = mtimeMillis,
            spec = ExifDateShiftSpec(
                mode = BatchDateMode.SIGNED_OFFSET,
                hours = 2,
                useFileModifiedFallback = true,
            ),
            zoneId = ZoneOffset.UTC,
        )
        assertTrue(withFallback.usedFallback)
        assertEquals("2026:06:15 14:20:00", withFallback.beforeTimestamp)
        assertEquals("2026:06:15 16:20:00", withFallback.afterTimestamp)
    }

    @Test
    fun handlesFixedBaseModeValidation() {
        val valid = ExifDateMath.computeShiftedTimestamp(
            originalExifDate = null,
            fileLastModifiedMillis = null,
            spec = ExifDateShiftSpec(
                mode = BatchDateMode.FIXED_BASE,
                fixedBaseTimestamp = "2026:07:04 09:00:00",
            ),
        )
        assertEquals("2026:07:04 09:00:00", valid.afterTimestamp)
        assertNull(valid.warning)

        val invalid = ExifDateMath.computeShiftedTimestamp(
            originalExifDate = "2025:01:01 00:00:00",
            fileLastModifiedMillis = null,
            spec = ExifDateShiftSpec(
                mode = BatchDateMode.FIXED_BASE,
                fixedBaseTimestamp = "2025:02:30 12:00:00",
            ),
        )
        assertNull(invalid.afterTimestamp)
        assertNotNull(invalid.warning)
    }

    @Test
    fun validatesAndClampsGpsCoordinates() {
        assertEquals(GpsValidationResult.Cleared, ExifDateMath.validateGpsInput("", "  "))
        assertTrue(ExifDateMath.validateGpsInput("23.8103", "") is GpsValidationResult.Invalid)
        assertTrue(ExifDateMath.validateGpsInput("abc", "90.4125") is GpsValidationResult.Invalid)
        assertTrue(ExifDateMath.validateGpsInput("91.0", "0.0") is GpsValidationResult.Invalid)
        assertTrue(ExifDateMath.validateGpsInput("0.0", "-181.0") is GpsValidationResult.Invalid)
        assertEquals(
            GpsValidationResult.Valid(GpsCoordinate(23.810332, 90.412518)),
            ExifDateMath.validateGpsInput("23.810332", "90.412518"),
        )

        assertEquals(GpsCoordinate(90.0, -180.0), ExifDateMath.clampGpsCoordinates(123.4, -220.0))
        assertEquals(GpsCoordinate(-90.0, 180.0), ExifDateMath.clampGpsCoordinates(-99.0, 300.0))
        assertEquals(GpsCoordinate(0.0, 0.0), ExifDateMath.clampGpsCoordinates(Double.NaN, Double.POSITIVE_INFINITY))
        assertEquals("23.810332", ExifDateMath.formatDecimalCoord(23.810332))
    }
}
