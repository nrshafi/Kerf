package io.github.nrshafi.kerf.tools.media

enum class VideoTargetSizePreset(
    val label: String,
    val targetBytes: Long?,
) {
    AUTO("Auto", null),
    MB_8("~8 MB", 8L * 1024L * 1024L),
    MB_25("~25 MB", 25L * 1024L * 1024L),
    MB_50("~50 MB", 50L * 1024L * 1024L),
}

data class BitratePlan(
    val videoBitrateBps: Int,
    val audioBitrateBps: Int,
    val recommendedMaxHeightPx: Int?,
)

/**
 * Computes approximate video/audio bitrates and optional resolution caps to target a file size
 * budget across Android MediaCodec encoders, with progressive safety margins on retries.
 */
object VideoBitrateCalculator {
    const val MIN_VIDEO_BITRATE_BPS = 180_000
    const val MAX_VIDEO_BITRATE_BPS = 12_000_000
    private const val OVERSHOOT_FACTOR = 1.05

    fun calculate(
        targetBytes: Long,
        durationMs: Long,
        includeAudio: Boolean,
        retryStep: Int = 0,
    ): BitratePlan {
        val safetyFactor = when (retryStep.coerceIn(0, 2)) {
            0 -> 0.90
            1 -> 0.72
            else -> 0.55
        }
        val durationSec = durationMs.coerceAtLeast(1_000L) / 1000.0
        val safeTargetBytes = targetBytes.coerceAtLeast(1L)
        val totalBps = ((safeTargetBytes * 8.0 * safetyFactor) / durationSec).toLong()
        val audioBps = if (!includeAudio) {
            0
        } else {
            when {
                totalBps < 450_000L -> 64_000
                totalBps < 1_000_000L -> 96_000
                else -> 128_000
            }
        }
        val videoBps = (totalBps - audioBps)
            .coerceIn(MIN_VIDEO_BITRATE_BPS.toLong(), MAX_VIDEO_BITRATE_BPS.toLong())
            .toInt()
        val recommendedMaxHeight = when {
            videoBps < 650_000 -> 480
            videoBps < 1_800_000 -> 720
            else -> null
        }
        return BitratePlan(
            videoBitrateBps = videoBps,
            audioBitrateBps = audioBps,
            recommendedMaxHeightPx = recommendedMaxHeight,
        )
    }

    fun didOvershootTarget(outputBytes: Long, targetBytes: Long?): Boolean {
        val target = targetBytes ?: return false
        return target > 0L && outputBytes > (target * OVERSHOOT_FACTOR).toLong()
    }
}
