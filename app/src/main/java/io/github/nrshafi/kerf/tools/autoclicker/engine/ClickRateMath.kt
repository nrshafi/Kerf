package io.github.nrshafi.kerf.tools.autoclicker.engine

import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.HumanizationConfig
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class IntervalUnit(
    val label: String,
    val millisPerUnit: Long,
) {
    MS("ms", 1L),
    SECONDS("sec", 1_000L),
    MINUTES("min", 60_000L),
}

data class SpeedPreset(
    val label: String,
    val delayMs: Long,
)

data class HumanizationPreset(
    val label: String,
    val config: HumanizationConfig,
)

data class CyclePaceSummary(
    val enabledSteps: Int,
    val actionsPerCycle: Int,
    val estimatedCycleMs: Long,
    val actionsPerSecond: Double,
    val hasSub50msWarning: Boolean,
)

object ClickRateMath {
    const val SHELL_OVERHEAD_THRESHOLD_MS = 50L
    const val MIN_NORM_BOUND = 0.02f
    const val MAX_NORM_BOUND = 0.98f

    val speedPresets: List<SpeedPreset> = listOf(
        SpeedPreset("Turbo 50ms", 50L),
        SpeedPreset("Fast 200ms", 200L),
        SpeedPreset("Steady 1s", 1_000L),
        SpeedPreset("Slow 3s", 3_000L),
        SpeedPreset("Reader 8s", 8_000L),
    )

    val humanizationPresets: List<HumanizationPreset> = listOf(
        HumanizationPreset("Off", HumanizationConfig(delayJitterPercent = 0, positionScatterPx = 0, durationVarianceMs = 0)),
        HumanizationPreset("Subtle", HumanizationConfig(delayJitterPercent = 10, positionScatterPx = 6, durationVarianceMs = 10)),
        HumanizationPreset("Natural", HumanizationConfig(delayJitterPercent = 20, positionScatterPx = 14, durationVarianceMs = 20)),
    )

    fun bestUnitFor(delayMs: Long): IntervalUnit = when {
        delayMs >= 60_000L && delayMs % 60_000L == 0L -> IntervalUnit.MINUTES
        delayMs >= 1_000L -> IntervalUnit.SECONDS
        else -> IntervalUnit.MS
    }

    fun toUnitInput(delayMs: Long, unit: IntervalUnit): String {
        val value = delayMs.coerceAtLeast(0L).toDouble() / unit.millisPerUnit.toDouble()
        return if (unit == IntervalUnit.MS) {
            delayMs.coerceAtLeast(0L).toString()
        } else {
            val formatted = String.format(Locale.US, "%.2f", value)
            formatted.trimEnd('0').trimEnd('.')
        }
    }

    fun fromUnitInput(
        rawValue: String,
        unit: IntervalUnit,
        minMs: Long = 15L,
        maxMs: Long = 3_600_000L,
    ): Long? {
        val parsed = rawValue.trim().replace(',', '.').toDoubleOrNull() ?: return null
        if (!parsed.isFinite() || parsed < 0.0) return null
        val millis = (parsed * unit.millisPerUnit.toDouble()).roundToLong()
        return millis.coerceIn(minMs, maxMs)
    }

    fun formatDelayShort(delayMs: Long): String {
        val safe = delayMs.coerceAtLeast(0L)
        return when {
            safe < 1_000L -> "$safe ms"
            safe < 60_000L -> {
                val sec = safe / 1_000.0
                val formatted = String.format(Locale.US, "%.1f", sec).removeSuffix(".0")
                "$formatted s"
            }
            else -> {
                val mins = safe / 60_000L
                val remSec = (safe % 60_000L) / 1_000L
                if (remSec == 0L) "${mins}m" else "${mins}m ${remSec}s"
            }
        }
    }

    fun summarizeProfile(profile: ClickProfile): CyclePaceSummary {
        val enabled = profile.steps.filter { it.enabled }
        if (enabled.isEmpty()) {
            return CyclePaceSummary(
                enabledSteps = 0,
                actionsPerCycle = 0,
                estimatedCycleMs = 0L,
                actionsPerSecond = 0.0,
                hasSub50msWarning = false,
            )
        }
        var totalMs = 0L
        var totalActions = 0
        var sub50Warning = false
        for (step in enabled) {
            val repeats = step.repeatCount.coerceAtLeast(1)
            val actionDur = when (val a = step.action) {
                is ClickAction.Tap -> a.pressDurationMs.coerceAtLeast(0L)
                is ClickAction.Hold -> a.holdDurationMs.coerceAtLeast(0L)
                is ClickAction.Swipe -> a.swipeDurationMs.coerceAtLeast(0L)
                is ClickAction.MultiTap -> a.pressDurationMs.coerceAtLeast(0L) * a.points.size.coerceAtLeast(1)
                is ClickAction.GlobalAction -> 40L
                is ClickAction.DelayOnly -> a.waitMs.coerceAtLeast(0L)
            }
            val waitAfter = if (step.action is ClickAction.DelayOnly) 0L else step.delayAfterMs.coerceAtLeast(0L)
            totalMs += (actionDur + waitAfter) * repeats
            if (step.action !is ClickAction.DelayOnly) {
                totalActions += repeats
                if (step.delayAfterMs < SHELL_OVERHEAD_THRESHOLD_MS) {
                    sub50Warning = true
                }
            }
        }
        val aps = if (totalMs > 0L && totalActions > 0) {
            totalActions * 1_000.0 / totalMs.toDouble()
        } else {
            0.0
        }
        return CyclePaceSummary(
            enabledSteps = enabled.size,
            actionsPerCycle = totalActions,
            estimatedCycleMs = totalMs,
            actionsPerSecond = aps,
            hasSub50msWarning = sub50Warning,
        )
    }

    fun formatPaceBadge(summary: CyclePaceSummary): String {
        if (summary.enabledSteps == 0) return "No active steps"
        if (summary.actionsPerCycle == 0) {
            return "Wait ${formatDelayShort(summary.estimatedCycleMs)}"
        }
        val rateText = if (summary.actionsPerSecond >= 1.0) {
            val num = String.format(Locale.US, "%.1f", summary.actionsPerSecond).removeSuffix(".0")
            "~$num/s"
        } else {
            val perMin = summary.actionsPerSecond * 60.0
            val num = String.format(Locale.US, "%.1f", perMin).removeSuffix(".0")
            "~$num/min"
        }
        return "$rateText • ${formatDelayShort(summary.estimatedCycleMs)}/cycle"
    }

    fun clampNormalized(value: Float): Float =
        if (value.isFinite()) value.coerceIn(MIN_NORM_BOUND, MAX_NORM_BOUND) else 0.5f

    fun snapNormalized(value: Float, snapEnabled: Boolean, step: Float = 0.05f): Float {
        val clamped = clampNormalized(value)
        if (!snapEnabled || step <= 0f) return clamped
        val snapped = (clamped / step).roundToInt() * step
        return clampNormalized(snapped)
    }

    fun nudgeNormalized(value: Float, delta: Float): Float = clampNormalized(value + delta)
}
