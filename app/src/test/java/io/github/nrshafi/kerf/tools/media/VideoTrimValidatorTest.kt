package io.github.nrshafi.kerf.tools.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTrimValidatorTest {

    @Test
    fun clampsOutOfBoundsAndEnforcesMinimumDuration() {
        val full = VideoTrimValidator.normalize(startMs = 0L, endMs = 10_000L, durationMs = 10_000L)
        assertEquals(0L, full.startMs)
        assertEquals(10_000L, full.endMs)
        assertFalse(full.isTrimmed)

        val clamped = VideoTrimValidator.normalize(startMs = -500L, endMs = 99_000L, durationMs = 10_000L)
        assertEquals(0L, clamped.startMs)
        assertEquals(10_000L, clamped.endMs)
        assertFalse(clamped.isTrimmed)

        val inverted = VideoTrimValidator.normalize(startMs = 8_000L, endMs = 2_000L, durationMs = 10_000L)
        assertEquals(8_000L, inverted.startMs)
        assertEquals(8_500L, inverted.endMs)
        assertTrue(inverted.isTrimmed)
        assertEquals(500L, inverted.durationMs)

        val nearEnd = VideoTrimValidator.normalize(startMs = 10_000L, endMs = 10_000L, durationMs = 10_000L)
        assertEquals(9_500L, nearEnd.startMs)
        assertEquals(10_000L, nearEnd.endMs)
        assertTrue(nearEnd.isTrimmed)
    }

    @Test
    fun handlesSubMinimumDurationAndFormatsTimestamps() {
        val tiny = VideoTrimValidator.normalize(startMs = 100L, endMs = 200L, durationMs = 300L)
        assertEquals(0L, tiny.startMs)
        assertEquals(300L, tiny.endMs)
        assertFalse(tiny.isTrimmed)

        assertEquals("00:00", VideoTrimValidator.formatDurationMs(0L))
        assertEquals("00:05", VideoTrimValidator.formatDurationMs(5_100L))
        assertEquals("01:23", VideoTrimValidator.formatDurationMs(83_000L))
        assertEquals("1:02:03", VideoTrimValidator.formatDurationMs(3_723_000L))
    }
}
