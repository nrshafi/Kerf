package io.github.nrshafi.kerf.tools.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoBitrateCalculatorTest {

    @Test
    fun calculatesReasonableBitrateAndRecommendedHeightCaps() {
        val longLowBitrate = VideoBitrateCalculator.calculate(
            targetBytes = 8L * 1024L * 1024L,
            durationMs = 180_000L,
            includeAudio = true,
            retryStep = 0,
        )
        assertEquals(64_000, longLowBitrate.audioBitrateBps)
        assertTrue(longLowBitrate.videoBitrateBps in VideoBitrateCalculator.MIN_VIDEO_BITRATE_BPS..649_999)
        assertEquals(480, longLowBitrate.recommendedMaxHeightPx)

        val medium = VideoBitrateCalculator.calculate(
            targetBytes = 25L * 1024L * 1024L,
            durationMs = 120_000L,
            includeAudio = true,
            retryStep = 0,
        )
        assertEquals(128_000, medium.audioBitrateBps)
        assertEquals(720, medium.recommendedMaxHeightPx)

        val shortHigh = VideoBitrateCalculator.calculate(
            targetBytes = 50L * 1024L * 1024L,
            durationMs = 10_000L,
            includeAudio = true,
            retryStep = 0,
        )
        assertEquals(VideoBitrateCalculator.MAX_VIDEO_BITRATE_BPS, shortHigh.videoBitrateBps)
        assertNull(shortHigh.recommendedMaxHeightPx)
    }

    @Test
    fun enforcesFloorAndZeroAudioWhenMuted() {
        val ultraLong = VideoBitrateCalculator.calculate(
            targetBytes = 8L * 1024L * 1024L,
            durationMs = 3_600_000L,
            includeAudio = false,
            retryStep = 2,
        )
        assertEquals(0, ultraLong.audioBitrateBps)
        assertEquals(VideoBitrateCalculator.MIN_VIDEO_BITRATE_BPS, ultraLong.videoBitrateBps)
        assertEquals(480, ultraLong.recommendedMaxHeightPx)
    }

    @Test
    fun retryStepsLowerBitrateAndDetectOvershoot() {
        val target = 25L * 1024L * 1024L
        val step0 = VideoBitrateCalculator.calculate(target, 60_000L, includeAudio = true, retryStep = 0)
        val step1 = VideoBitrateCalculator.calculate(target, 60_000L, includeAudio = true, retryStep = 1)
        val step2 = VideoBitrateCalculator.calculate(target, 60_000L, includeAudio = true, retryStep = 2)

        assertTrue(step0.videoBitrateBps > step1.videoBitrateBps)
        assertTrue(step1.videoBitrateBps > step2.videoBitrateBps)

        assertFalse(VideoBitrateCalculator.didOvershootTarget(target, target))
        assertFalse(VideoBitrateCalculator.didOvershootTarget((target * 1.04).toLong(), target))
        assertTrue(VideoBitrateCalculator.didOvershootTarget((target * 1.06).toLong(), target))
        assertFalse(VideoBitrateCalculator.didOvershootTarget(target * 2, null))
    }
}
