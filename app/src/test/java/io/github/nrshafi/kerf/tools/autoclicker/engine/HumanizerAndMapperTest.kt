package io.github.nrshafi.kerf.tools.autoclicker.engine

import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickBackend
import io.github.nrshafi.kerf.tools.autoclicker.domain.HumanizationConfig
import io.github.nrshafi.kerf.tools.autoclicker.domain.ScreenOrientationTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class HumanizerAndMapperTest {
    @Test
    fun coordinateMapperScalesAndClampsSafelyAcrossOrientations() {
        val portraitCenter = CoordinateMapper.toPixel(0.5f, 0.5f, 1080, 2400)
        assertEquals(540f, portraitCenter.x, 0.01f)
        assertEquals(1200f, portraitCenter.y, 0.01f)

        val landscapeCenter = CoordinateMapper.toPixel(0.5f, 0.5f, 2400, 1080)
        assertEquals(1200f, landscapeCenter.x, 0.01f)
        assertEquals(540f, landscapeCenter.y, 0.01f)

        val topLeftEdge = CoordinateMapper.toPixel(0f, 0f, 1080, 2400)
        assertEquals(4f, topLeftEdge.x, 0.01f)
        assertEquals(4f, topLeftEdge.y, 0.01f)

        val bottomRightEdge = CoordinateMapper.toPixel(1f, 1f, 1080, 2400)
        assertEquals(1076f, bottomRightEdge.x, 0.01f)
        assertEquals(2396f, bottomRightEdge.y, 0.01f)

        assertFalse(CoordinateMapper.isOrientationMismatch(ScreenOrientationTag.PORTRAIT, 1080, 2400))
        assertTrue(CoordinateMapper.isOrientationMismatch(ScreenOrientationTag.PORTRAIT, 2400, 1080))
    }

    @Test
    fun humanizerNeverScattersOutsideDisplayBoundsEvenAtCorners() {
        val humanizer = Humanizer(Random(42))
        val cfg = HumanizationConfig(delayJitterPercent = 40, positionScatterPx = 30, durationVarianceMs = 40)
        val corners = listOf(
            PixelPoint(0f, 0f),
            PixelPoint(1080f, 0f),
            PixelPoint(0f, 2400f),
            PixelPoint(1080f, 2400f),
        )
        repeat(100) {
            for (corner in corners) {
                val scattered = humanizer.scatterPoint(corner, cfg, 1080, 2400)
                assertTrue("x=${scattered.x}", scattered.x in 4f..1076f)
                assertTrue("y=${scattered.y}", scattered.y in 4f..2396f)
            }
        }
    }

    @Test
    fun humanizerClampsDelayJitterAndMinimumSafeFloor() {
        val humanizer = Humanizer(Random(7))
        val cfg = HumanizationConfig(delayJitterPercent = 20, positionScatterPx = 0, durationVarianceMs = 20)
        repeat(50) {
            val d = humanizer.jitterDelayMs(100L, cfg, ClickBackend.ACCESSIBILITY)
            assertTrue("delay=$d out of [80, 120]", d in 80L..120L)

            val floorA11y = humanizer.jitterDelayMs(5L, cfg, ClickBackend.ACCESSIBILITY)
            assertTrue("floorA11y=$floorA11y", floorA11y >= 25L)

            val floorShizuku = humanizer.jitterDelayMs(5L, cfg, ClickBackend.SHIZUKU)
            assertTrue("floorShizuku=$floorShizuku", floorShizuku >= 15L)

            val dur = humanizer.jitterDurationMs(35L, cfg, minDurationMs = 15L)
            assertTrue("dur=$dur", dur in 15L..55L)
        }
    }
}
