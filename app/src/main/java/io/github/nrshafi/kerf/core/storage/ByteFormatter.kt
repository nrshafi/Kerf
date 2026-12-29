package io.github.nrshafi.kerf.core.storage

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

object ByteFormatter {
    private val decimalUnits = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
    private val oneDecimal = ThreadLocal.withInitial {
        DecimalFormat("0.#", DecimalFormatSymbols(Locale.US))
    }
    private val exactGrouped = ThreadLocal.withInitial {
        DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))
    }

    /**
     * Formats bytes using decimal SI units (1 KB = 1,000 B) matching Android Settings storage display.
     */
    fun formatDecimal(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1_000L) return "$safe B"
        var value = safe.toDouble()
        var unitIndex = 0
        while (value >= 1_000.0 && unitIndex < decimalUnits.lastIndex) {
            value /= 1_000.0
            unitIndex++
        }
        val formatted = oneDecimal.get()?.format(value) ?: String.format(Locale.US, "%.1f", value)
        return "$formatted ${decimalUnits[unitIndex]}"
    }

    fun formatExactBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val grouped = exactGrouped.get()?.format(safe) ?: safe.toString()
        return "$grouped bytes"
    }

    fun formatSavings(inputBytes: Long, outputBytes: Long): String {
        if (inputBytes <= 0L) return "0 B"
        val delta = inputBytes - outputBytes
        val percent = (abs(delta).toDouble() / inputBytes.toDouble() * 100.0).toInt()
        return when {
            delta > 0L -> "Saved ${formatDecimal(delta)} ($percent%)"
            delta < 0L -> "Larger by ${formatDecimal(-delta)} ($percent%)"
            else -> "No size change (0%)"
        }
    }
}
