package io.github.nrshafi.kerf.tools.light.engine

object AutoOffTimerEngine {
    fun durationMillisForMinutes(minutes: Int): Long = minutes.coerceAtLeast(0).toLong() * 60_000L

    fun remainingSeconds(deadlineEpochMillis: Long?, nowEpochMillis: Long): Long {
        val deadline = deadlineEpochMillis ?: return 0L
        val remainingMs = (deadline - nowEpochMillis).coerceAtLeast(0L)
        return (remainingMs + 999L) / 1_000L
    }

    fun isExpired(deadlineEpochMillis: Long?, nowEpochMillis: Long): Boolean {
        val deadline = deadlineEpochMillis ?: return false
        return nowEpochMillis >= deadline
    }

    fun formatCountdown(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val mins = (safe % 3600L) / 60L
        val secs = safe % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, mins, secs)
        } else {
            "%02d:%02d".format(mins, secs)
        }
    }
}

object BatteryGuardPolicy {
    fun shouldShutOff(
        batteryPercent: Int,
        isCharging: Boolean,
        thresholdPercent: Int,
    ): Boolean {
        if (thresholdPercent <= 0 || isCharging) return false
        if (batteryPercent < 0 || batteryPercent > 100) return false
        return batteryPercent <= thresholdPercent
    }
}
