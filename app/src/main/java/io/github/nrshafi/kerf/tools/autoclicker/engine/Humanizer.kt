package io.github.nrshafi.kerf.tools.autoclicker.engine

import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickBackend
import io.github.nrshafi.kerf.tools.autoclicker.domain.HumanizationConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Deterministic PRNG-injectable humanizer computing safe clamped delay jitter,
 * circular scatter offset inside display bounds, and press-duration variance.
 */
class Humanizer(
    private val random: Random = Random.Default,
) {
    fun minSafeDelayMs(backend: ClickBackend): Long = when (backend) {
        ClickBackend.ACCESSIBILITY -> MIN_DELAY_ACCESSIBILITY_MS
        ClickBackend.SHIZUKU -> MIN_DELAY_SHIZUKU_MS
    }

    fun jitterDelayMs(
        baseDelayMs: Long,
        config: HumanizationConfig,
        backend: ClickBackend,
    ): Long {
        val minSafe = minSafeDelayMs(backend)
        val safeBase = baseDelayMs.coerceAtLeast(minSafe)
        val pct = config.delayJitterPercent.coerceIn(0, 40)
        if (pct == 0) return safeBase
        val fraction = (random.nextDouble() * 2.0 - 1.0) * (pct / 100.0)
        return (safeBase * (1.0 + fraction)).roundToLong().coerceAtLeast(minSafe)
    }

    fun scatterPoint(
        point: PixelPoint,
        config: HumanizationConfig,
        displayWidthPx: Int,
        displayHeightPx: Int,
    ): PixelPoint {
        val maxRadius = config.positionScatterPx.coerceIn(0, 30)
        if (maxRadius == 0) {
            return CoordinateMapper.clampPixel(point.x, point.y, displayWidthPx, displayHeightPx)
        }
        val angle = random.nextDouble() * 2.0 * PI
        val radius = sqrt(random.nextDouble()) * maxRadius
        val dx = (cos(angle) * radius).toFloat()
        val dy = (sin(angle) * radius).toFloat()
        return CoordinateMapper.clampPixel(
            xPx = point.x + dx,
            yPx = point.y + dy,
            displayWidthPx = displayWidthPx,
            displayHeightPx = displayHeightPx,
        )
    }

    fun jitterDurationMs(
        baseDurationMs: Long,
        config: HumanizationConfig,
        minDurationMs: Long = 15L,
    ): Long {
        val safeBase = baseDurationMs.coerceAtLeast(minDurationMs)
        val variance = config.durationVarianceMs.coerceIn(0, 40)
        if (variance == 0) return safeBase
        val delta = random.nextInt(-variance, variance + 1).toLong()
        return (safeBase + delta).coerceAtLeast(minDurationMs)
    }

    companion object {
        const val MIN_DELAY_ACCESSIBILITY_MS = 25L
        const val MIN_DELAY_SHIZUKU_MS = 15L
    }
}
