package io.github.nrshafi.kerf.tools.autoclicker.engine

import io.github.nrshafi.kerf.tools.autoclicker.domain.ScreenOrientationTag
import kotlin.math.roundToInt

data class PixelPoint(
    val x: Float,
    val y: Float,
)

object CoordinateMapper {
    const val SAFE_EDGE_INSET_PX = 4f

    fun toPixel(
        xNorm: Float,
        yNorm: Float,
        displayWidthPx: Int,
        displayHeightPx: Int,
    ): PixelPoint {
        val maxX = (displayWidthPx - SAFE_EDGE_INSET_PX).coerceAtLeast(SAFE_EDGE_INSET_PX)
        val maxY = (displayHeightPx - SAFE_EDGE_INSET_PX).coerceAtLeast(SAFE_EDGE_INSET_PX)
        val rawX = xNorm.coerceIn(0f, 1f) * displayWidthPx
        val rawY = yNorm.coerceIn(0f, 1f) * displayHeightPx
        return PixelPoint(
            x = rawX.coerceIn(SAFE_EDGE_INSET_PX, maxX),
            y = rawY.coerceIn(SAFE_EDGE_INSET_PX, maxY),
        )
    }

    fun toNormalized(
        xPx: Float,
        yPx: Float,
        displayWidthPx: Int,
        displayHeightPx: Int,
    ): Pair<Float, Float> {
        val safeW = displayWidthPx.coerceAtLeast(1).toFloat()
        val safeH = displayHeightPx.coerceAtLeast(1).toFloat()
        return (xPx / safeW).coerceIn(0f, 1f) to (yPx / safeH).coerceIn(0f, 1f)
    }

    fun clampPixel(
        xPx: Float,
        yPx: Float,
        displayWidthPx: Int,
        displayHeightPx: Int,
    ): PixelPoint {
        val maxX = (displayWidthPx - SAFE_EDGE_INSET_PX).coerceAtLeast(SAFE_EDGE_INSET_PX)
        val maxY = (displayHeightPx - SAFE_EDGE_INSET_PX).coerceAtLeast(SAFE_EDGE_INSET_PX)
        return PixelPoint(
            x = xPx.coerceIn(SAFE_EDGE_INSET_PX, maxX),
            y = yPx.coerceIn(SAFE_EDGE_INSET_PX, maxY),
        )
    }

    fun orientationFor(displayWidthPx: Int, displayHeightPx: Int): ScreenOrientationTag =
        if (displayWidthPx > displayHeightPx) ScreenOrientationTag.LANDSCAPE else ScreenOrientationTag.PORTRAIT

    fun isOrientationMismatch(
        recorded: ScreenOrientationTag,
        currentWidthPx: Int,
        currentHeightPx: Int,
    ): Boolean = recorded != orientationFor(currentWidthPx, currentHeightPx)

    fun formatPercent(norm: Float): String = "${(norm.coerceIn(0f, 1f) * 100f).roundToInt()}%"
}
