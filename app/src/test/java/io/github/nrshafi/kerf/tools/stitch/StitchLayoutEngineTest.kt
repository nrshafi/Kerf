package io.github.nrshafi.kerf.tools.stitch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StitchLayoutEngineTest {
    @Test
    fun verticalLayoutNormalizesWidthsAndAppliesGapAndPadding() {
        val sources = listOf(
            SourceImageSize(1000, 500),
            SourceImageSize(500, 500), // scaled 2x to 1000x1000
        )
        val plan = StitchLayoutEngine.computeLayout(
            sources = sources,
            direction = StitchDirection.VERTICAL,
            gapPx = 10,
            paddingPx = 20,
        )
        assertFalse(plan.wasDownscaled)
        assertEquals(1040, plan.canvasWidth)
        assertEquals(1550, plan.canvasHeight)
        assertEquals(StitchPlacement(0, 20, 20, 1000, 500), plan.placements[0])
        assertEquals(StitchPlacement(1, 20, 530, 1000, 1000), plan.placements[1])
    }

    @Test
    fun horizontalLayoutNormalizesHeights() {
        val sources = listOf(
            SourceImageSize(400, 800),
            SourceImageSize(200, 400), // scaled 2x to 400x800
        )
        val plan = StitchLayoutEngine.computeLayout(
            sources = sources,
            direction = StitchDirection.HORIZONTAL,
            gapPx = 8,
            paddingPx = 0,
        )
        assertFalse(plan.wasDownscaled)
        assertEquals(808, plan.canvasWidth)
        assertEquals(800, plan.canvasHeight)
        assertEquals(StitchPlacement(1, 408, 0, 400, 800), plan.placements[1])
    }

    @Test
    fun downscalesWhenExceedingSafetyCaps() {
        val tallSources = List(10) { SourceImageSize(3000, 4000) }
        val plan = StitchLayoutEngine.computeLayout(
            sources = tallSources,
            direction = StitchDirection.VERTICAL,
            gapPx = 0,
            paddingPx = 0,
        )
        assertTrue(plan.wasDownscaled)
        assertTrue(plan.canvasHeight <= StitchLayoutEngine.MAX_VERTICAL_HEIGHT)
        assertTrue(plan.canvasWidth.toLong() * plan.canvasHeight.toLong() <= StitchLayoutEngine.MAX_TOTAL_PIXELS)
    }
}
