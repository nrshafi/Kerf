package io.github.nrshafi.kerf.tools.light.engine

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

data class HsvColor(
    val hue: Float,
    val saturation: Float,
    val value: Float,
)

/**
 * Pure-Kotlin Planckian blackbody Kelvin-to-sRGB converter (1800K..9000K) and HSV helpers.
 * Zero dependency on android.graphics.Color so everything runs in JVM unit tests.
 */
object KelvinColorMath {
    const val MIN_KELVIN = 1800
    const val MAX_KELVIN = 9000

    fun kelvinToRgbInt(kelvin: Int): Int {
        val temp = kelvin.coerceIn(MIN_KELVIN, MAX_KELVIN) / 100.0
        val red: Double
        val green: Double
        val blue: Double

        if (temp <= 66.0) {
            red = 255.0
            green = 99.4708025861 * ln(temp) - 161.1195681661
            blue = if (temp <= 19.0) {
                0.0
            } else {
                138.5177312231 * ln(temp - 10.0) - 305.0447927307
            }
        } else {
            red = 329.698727446 * (temp - 60.0).pow(-0.1332047592)
            green = 288.1221695283 * (temp - 60.0).pow(-0.0755148492)
            blue = 255.0
        }

        val r = red.roundToInt().coerceIn(0, 255)
        val g = green.roundToInt().coerceIn(0, 255)
        val b = blue.roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun hsvToRgbInt(hue: Float, saturation: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun rgbIntToHsv(argb: Int): HsvColor {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        val hue = when {
            delta == 0f -> 0f
            max == r -> 60f * (((g - b) / delta) % 6f)
            max == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }
        val sat = if (max == 0f) 0f else delta / max
        return HsvColor(hue = hue, saturation = sat, value = max)
    }

    fun formatHex(argb: Int): String {
        val rgb = argb and 0x00FFFFFF
        return "#%06X".format(rgb)
    }

    fun parseHexColor(hex: String): Int? {
        val clean = hex.trim().removePrefix("#")
        if (clean.length != 6) return null
        val rgb = clean.toIntOrNull(16) ?: return null
        return (0xFF shl 24) or rgb
    }

    /**
     * Deterministic gentle warm-candle luminance variation in [0.72f, 1.0f].
     */
    fun candleFlickerLuminance(stepIndex: Int): Float {
        val t = stepIndex * 0.43
        val wave = 0.55 * sin(t) + 0.30 * sin(t * 2.37 + 1.1) + 0.15 * sin(t * 5.13 + 2.4)
        val normalized = ((wave + 1.0) / 2.0).toFloat().coerceIn(0f, 1f)
        return 0.72f + normalized * 0.28f
    }
}
