package io.github.nrshafi.kerf.tools.img2pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagesToPdfLayoutTest {
    @Test
    fun preservesAspectRatioOnA4AndLetter() {
        val a4 = ImagesToPdfEngine.computePageLayout(
            imgWidth = 2000,
            imgHeight = 1000,
            pagePreset = PdfPagePreset.A4,
            marginPreset = PdfMarginPreset.NORMAL,
        )
        assertEquals(595, a4.pageWidthPt)
        assertEquals(842, a4.pageHeightPt)
        val drawW = a4.drawRight - a4.drawLeft
        val drawH = a4.drawBottom - a4.drawTop
        assertEquals(2.0f, drawW / drawH, 0.01f)
        assertTrue(a4.drawLeft >= 36f - 0.01f)
        assertTrue(a4.drawRight <= 595f - 36f + 0.01f)

        val letter = ImagesToPdfEngine.computePageLayout(
            imgWidth = 1000,
            imgHeight = 2000,
            pagePreset = PdfPagePreset.LETTER,
            marginPreset = PdfMarginPreset.SMALL,
        )
        assertEquals(612, letter.pageWidthPt)
        assertEquals(792, letter.pageHeightPt)
        assertEquals(0.5f, (letter.drawRight - letter.drawLeft) / (letter.drawBottom - letter.drawTop), 0.01f)
    }

    @Test
    fun fitImageClampsMaxDimensionAndHandlesZeroSize() {
        val fit = ImagesToPdfEngine.computePageLayout(
            imgWidth = 4000,
            imgHeight = 2000,
            pagePreset = PdfPagePreset.FIT_IMAGE,
            marginPreset = PdfMarginPreset.NONE,
        )
        assertEquals(1600, fit.pageWidthPt)
        assertEquals(800, fit.pageHeightPt)

        val zero = ImagesToPdfEngine.computePageLayout(0, 0, PdfPagePreset.A4, PdfMarginPreset.NONE)
        assertTrue(zero.drawRight > zero.drawLeft)
        assertTrue(zero.drawBottom > zero.drawTop)
    }
}
