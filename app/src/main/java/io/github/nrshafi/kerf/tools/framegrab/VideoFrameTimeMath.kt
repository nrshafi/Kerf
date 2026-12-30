package io.github.nrshafi.kerf.tools.framegrab

import java.util.Locale

object VideoFrameTimeMath {
    fun clampTimestampMs(timestampMs: Long, durationMs: Long): Long {
        val safeDuration = durationMs.coerceAtLeast(0L)
        return timestampMs.coerceIn(0L, safeDuration)
    }

    fun stepTimestampMs(currentMs: Long, deltaMs: Long, durationMs: Long): Long {
        return clampTimestampMs(currentMs + deltaMs, durationMs)
    }

    fun formatTimestamp(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
        } else {
            String.format(Locale.US, "%02d:%02d.%03d", minutes, seconds, millis)
        }
    }

    fun parseTimestampToMs(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(':')
        if (parts.size > 3) return null
        return try {
            val secPart = parts.last().toDouble()
            if (secPart < 0.0 || secPart.isNaN() || secPart.isInfinite()) return null
            val secMs = Math.round(secPart * 1000.0)
            val minutes = if (parts.size >= 2) parts[parts.size - 2].toLong() else 0L
            val hours = if (parts.size == 3) parts[0].toLong() else 0L
            if (minutes < 0L || hours < 0L) return null
            if (parts.size >= 2 && secPart >= 60.0) return null
            if (parts.size == 3 && minutes >= 60L) return null
            hours * 3_600_000L + minutes * 60_000L + secMs
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun buildOutputFileName(sourceDisplayName: String, timestampMs: Long): String {
        val rawStem = sourceDisplayName.substringBeforeLast('.')
        val cleanStem = rawStem
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
            .trim('_')
            .take(40)
            .ifEmpty { "video" }
        val clamped = timestampMs.coerceAtLeast(0L)
        val totalMinutes = clamped / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return String.format(Locale.US, "%s_frame_%02dm_%02ds_%03dms.png", cleanStem, totalMinutes, seconds, millis)
    }
}
