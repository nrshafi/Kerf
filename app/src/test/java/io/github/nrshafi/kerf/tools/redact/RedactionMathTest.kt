package io.github.nrshafi.kerf.tools.redact

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RedactionMathTest {
    @Test
    fun normalizesDragRectAndRejectsTinyTaps() {
        assertNull(RedactionMath.normalizeDragRect(10f, 10f, 10.5f, 10.5f, 200f, 200f))
        val rect = RedactionMath.normalizeDragRect(150f, 180f, 50f, -10f, 200f, 200f)
        assertNotNull(rect)
        if (rect != null) {
            assertEquals(0.25f, rect.left, 0.001f)
            assertEquals(0.75f, rect.right, 0.001f)
            assertEquals(0.0f, rect.top, 0.001f)
            assertEquals(0.9f, rect.bottom, 0.001f)
        }
    }

    @Test
    fun solidFillPixelateAndBlurConfineChangesToTargetRegion() {
        val w = 8
        val h = 8
        val sentinel = 0xFF123456.toInt()
        val solid = IntArray(w * h) { sentinel }
        RedactionMath.solidFillRegion(solid, w, h, 2, 2, 4, 4)
        assertEquals(0xFF000000.toInt(), solid[2 * w + 2])
        assertEquals(sentinel, solid[0])

        val pix = IntArray(w * h) { idx ->
            if (idx % 2 == 0) 0xFFFF0000.toInt() else 0xFF0000FF.toInt()
        }
        val outsideBefore = pix[0]
        RedactionMath.pixelateRegion(pix, w, h, 2, 2, 6, 6, blockSize = 4)
        assertEquals(outsideBefore, pix[0])
        assertEquals(pix[2 * w + 2], pix[2 * w + 3])
        assertEquals(pix[2 * w + 2], pix[5 * w + 5])

        val blur = IntArray(w * h) { 0xFF000000.toInt() }
        blur[3 * w + 3] = 0xFFFFFFFF.toInt()
        RedactionMath.boxBlurRegion(blur, w, h, 2, 2, 6, 6, radius = 1, passes = 2)
        assertEquals(0xFF000000.toInt(), blur[0])
        assertNotEquals(0xFFFFFFFF.toInt(), blur[3 * w + 3])
        assertNotEquals(0xFF000000.toInt(), blur[3 * w + 4])
    }
}
