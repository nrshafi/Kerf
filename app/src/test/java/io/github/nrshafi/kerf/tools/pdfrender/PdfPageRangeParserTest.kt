package io.github.nrshafi.kerf.tools.pdfrender

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfPageRangeParserTest {
    @Test
    fun parsesBlankSinglesRangesAndDeduplicates() {
        assertEquals(listOf(0, 1, 2, 3), PdfPageRangeParser.parsePageSelection("", 4).getOrThrow())
        assertEquals(listOf(0, 2, 3, 4, 6), PdfPageRangeParser.parsePageSelection("1, 3-5, 4, 7", 10).getOrThrow())
    }

    @Test
    fun rejectsInvalidReversedAndOutOfBoundsRanges() {
        assertTrue(PdfPageRangeParser.parsePageSelection("5-2", 10).isFailure)
        assertTrue(PdfPageRangeParser.parsePageSelection("0", 10).isFailure)
        assertTrue(PdfPageRangeParser.parsePageSelection("11", 10).isFailure)
        assertTrue(PdfPageRangeParser.parsePageSelection("abc", 10).isFailure)
        assertTrue(PdfPageRangeParser.parsePageSelection("", 0).isFailure)
    }

    @Test
    fun clampsLargeRenderDimensionsToMaxSide() {
        val (w, h) = PdfPageRangeParser.computeRenderDimensions(2000, 1000, 3f)
        assertEquals(4096, w)
        assertEquals(2048, h)

        val (sw, sh) = PdfPageRangeParser.computeRenderDimensions(595, 842, 2f)
        assertEquals(1190, sw)
        assertEquals(1684, sh)
    }
}
