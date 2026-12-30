package io.github.nrshafi.kerf.tools.light.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class KelvinColorMathTest {
    @Test
    fun kelvinBoundariesShiftWarmToCool() {
        val candle = KelvinColorMath.kelvinToRgbInt(1800)
        val daylight = KelvinColorMath.kelvinToRgbInt(6500)
        val cool = KelvinColorMath.kelvinToRgbInt(9000)

        // Candle 1800K should have strong red and low blue.
        val cR = (candle shr 16) and 0xFF
        val cB = candle and 0xFF
        assertTrue(cR > 240)
        assertTrue(cB < cR / 2)

        // Daylight 6500K should be near neutral white.
        val dR = (daylight shr 16) and 0xFF
        val dG = (daylight shr 8) and 0xFF
        val dB = daylight and 0xFF
        assertTrue(abs(dR - dB) < 25)
        assertTrue(dG > 235)

        // Cool 9000K should emphasize blue over red.
        val kR = (cool shr 16) and 0xFF
        val kB = cool and 0xFF
        assertTrue(kB > kR)

        // Out-of-range inputs clamp cleanly to boundaries.
        assertEquals(candle, KelvinColorMath.kelvinToRgbInt(500))
        assertEquals(cool, KelvinColorMath.kelvinToRgbInt(20_000))
    }

    @Test
    fun hsvAndHexRoundTripsWorkCleanly() {
        val original = 0xFF3B82F6.toInt()
        val hsv = KelvinColorMath.rgbIntToHsv(original)
        val rebuilt = KelvinColorMath.hsvToRgbInt(hsv.hue, hsv.saturation, hsv.value)
        assertTrue(abs(((original shr 16) and 0xFF) - ((rebuilt shr 16) and 0xFF)) <= 1)
        assertTrue(abs(((original shr 8) and 0xFF) - ((rebuilt shr 8) and 0xFF)) <= 1)
        assertTrue(abs((original and 0xFF) - (rebuilt and 0xFF)) <= 1)

        assertEquals("#3B82F6", KelvinColorMath.formatHex(original))
        assertEquals(original, KelvinColorMath.parseHexColor("#3b82f6"))
        assertNotNull(KelvinColorMath.parseHexColor("FFFFFF"))
        assertNull(KelvinColorMath.parseHexColor("XYZ"))
    }

    @Test
    fun candleFlickerLuminanceStaysGentleAndDeterministic() {
        for (i in 0..200) {
            val lum = KelvinColorMath.candleFlickerLuminance(i)
            assertTrue("lum=$lum out of bounds", lum in 0.72f..1.0f)
        }
        assertEquals(
            KelvinColorMath.candleFlickerLuminance(42),
            KelvinColorMath.candleFlickerLuminance(42),
            0.0f,
        )
    }
}
