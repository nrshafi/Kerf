package io.github.nrshafi.kerf.tools.media

import java.util.Locale

data class NormalizedTrimRange(
    val startMs: Long,
    val endMs: Long,
    val isTrimmed: Boolean,
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

object VideoTrimValidator {
    const val MIN_CLIP_DURATION_MS = 500L

    fun normalize(startMs: Long, endMs: Long, durationMs: Long): NormalizedTrimRange {
        if (durationMs <= 0L) {
            return NormalizedTrimRange(startMs = 0L, endMs = 0L, isTrimmed = false)
        }
        if (durationMs <= MIN_CLIP_DURATION_MS) {
            return NormalizedTrimRange(startMs = 0L, endMs = durationMs, isTrimmed = false)
        }
        val maxStart = (durationMs - MIN_CLIP_DURATION_MS).coerceAtLeast(0L)
        val clampedStart = startMs.coerceIn(0L, maxStart)
        val clampedEnd = endMs.coerceIn(clampedStart + MIN_CLIP_DURATION_MS, durationMs)
        val isTrimmed = clampedStart > 0L || clampedEnd < durationMs
        return NormalizedTrimRange(
            startMs = clampedStart,
            endMs = clampedEnd,
            isTrimmed = isTrimmed,
        )
    }

    fun formatDurationMs(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) + 500L) / 1_000L
        val hours = totalSec / 3_600L
        val minutes = (totalSec % 3_600L) / 60L
        val seconds = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}
