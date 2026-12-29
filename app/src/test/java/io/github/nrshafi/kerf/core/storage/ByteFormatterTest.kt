package io.github.nrshafi.kerf.core.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class ByteFormatterTest {
    @Test
    fun formatsDecimalUnitsConsistently() {
        assertEquals("0 B", ByteFormatter.formatDecimal(-50L))
        assertEquals("512 B", ByteFormatter.formatDecimal(512L))
        assertEquals("1 KB", ByteFormatter.formatDecimal(1_000L))
        assertEquals("1.5 MB", ByteFormatter.formatDecimal(1_500_000L))
        assertEquals("12.4 GB", ByteFormatter.formatDecimal(12_400_000_000L))
    }

    @Test
    fun formatsExactBytesWithGrouping() {
        assertEquals("1,234,567 bytes", ByteFormatter.formatExactBytes(1_234_567L))
    }

    @Test
    fun formatsSavingsDelta() {
        assertEquals("Saved 500 KB (50%)", ByteFormatter.formatSavings(1_000_000L, 500_000L))
        assertEquals("Larger by 200 KB (20%)", ByteFormatter.formatSavings(1_000_000L, 1_200_000L))
        assertEquals("No size change (0%)", ByteFormatter.formatSavings(1_000L, 1_000L))
    }
}
