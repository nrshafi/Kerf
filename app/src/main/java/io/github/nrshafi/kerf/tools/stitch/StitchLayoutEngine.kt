package io.github.nrshafi.kerf.tools.stitch

import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

object StitchLayoutEngine {
    const val MAX_VERTICAL_WIDTH = 4096
    const val MAX_VERTICAL_HEIGHT = 16384
    const val MAX_HORIZONTAL_WIDTH = 16384
    const val MAX_HORIZONTAL_HEIGHT = 4096
    const val MAX_TOTAL_PIXELS = 32_000_000L

    fun computeLayout(
        sources: List<SourceImageSize>,
        direction: StitchDirection,
        gapPx: Int,
        paddingPx: Int,
    ): StitchLayoutPlan {
        require(sources.isNotEmpty()) { "Add at least one image to stitch" }
        val safeGap = gapPx.coerceAtLeast(0)
        val safePadding = paddingPx.coerceAtLeast(0)
        val validSources = sources.map { SourceImageSize(it.width.coerceAtLeast(1), it.height.coerceAtLeast(1)) }

        var rawW: Int
        var rawH: Int
        val placements = ArrayList<StitchPlacement>(validSources.size)
        var downscaled = false

        if (direction == StitchDirection.VERTICAL) {
            val maxSourceWidth = validSources.maxOf { it.width }
            val targetWidth = min(maxSourceWidth, MAX_VERTICAL_WIDTH)
            if (targetWidth < maxSourceWidth) downscaled = true
            var cursorY = safePadding
            for ((index, src) in validSources.withIndex()) {
                val scaledH = (src.height.toDouble() * targetWidth.toDouble() / src.width.toDouble())
                    .roundToInt()
                    .coerceAtLeast(1)
                placements.add(StitchPlacement(index, safePadding, cursorY, targetWidth, scaledH))
                cursorY += scaledH
                if (index < validSources.lastIndex) cursorY += safeGap
            }
            rawW = targetWidth + safePadding * 2
            rawH = cursorY + safePadding
        } else {
            val maxSourceHeight = validSources.maxOf { it.height }
            val targetHeight = min(maxSourceHeight, MAX_HORIZONTAL_HEIGHT)
            if (targetHeight < maxSourceHeight) downscaled = true
            var cursorX = safePadding
            for ((index, src) in validSources.withIndex()) {
                val scaledW = (src.width.toDouble() * targetHeight.toDouble() / src.height.toDouble())
                    .roundToInt()
                    .coerceAtLeast(1)
                placements.add(StitchPlacement(index, cursorX, safePadding, scaledW, targetHeight))
                cursorX += scaledW
                if (index < validSources.lastIndex) cursorX += safeGap
            }
            rawW = cursorX + safePadding
            rawH = targetHeight + safePadding * 2
        }

        val maxW = if (direction == StitchDirection.VERTICAL) MAX_VERTICAL_WIDTH else MAX_HORIZONTAL_WIDTH
        val maxH = if (direction == StitchDirection.VERTICAL) MAX_VERTICAL_HEIGHT else MAX_HORIZONTAL_HEIGHT

        var scale = 1.0
        if (rawW > maxW) scale = min(scale, maxW.toDouble() / rawW.toDouble())
        if (rawH > maxH) scale = min(scale, maxH.toDouble() / rawH.toDouble())
        val totalPixels = rawW.toLong() * rawH.toLong()
        if (totalPixels > MAX_TOTAL_PIXELS) {
            scale = min(scale, sqrt(MAX_TOTAL_PIXELS.toDouble() / totalPixels.toDouble()))
        }

        if (scale < 1.0) {
            downscaled = true
            val scaledPad = (safePadding * scale).roundToInt().coerceAtLeast(0)
            val scaledGap = (safeGap * scale).roundToInt().coerceAtLeast(0)
            val scaledPlacements = ArrayList<StitchPlacement>(placements.size)
            if (direction == StitchDirection.VERTICAL) {
                var cursorY = scaledPad
                val scaledWidth = (placements.first().width * scale).roundToInt().coerceAtLeast(1)
                for ((i, p) in placements.withIndex()) {
                    val h = (p.height * scale).roundToInt().coerceAtLeast(1)
                    scaledPlacements.add(StitchPlacement(p.index, scaledPad, cursorY, scaledWidth, h))
                    cursorY += h
                    if (i < placements.lastIndex) cursorY += scaledGap
                }
                rawW = scaledWidth + scaledPad * 2
                rawH = cursorY + scaledPad
            } else {
                var cursorX = scaledPad
                val scaledHeight = (placements.first().height * scale).roundToInt().coerceAtLeast(1)
                for ((i, p) in placements.withIndex()) {
                    val w = (p.width * scale).roundToInt().coerceAtLeast(1)
                    scaledPlacements.add(StitchPlacement(p.index, cursorX, scaledPad, w, scaledHeight))
                    cursorX += w
                    if (i < placements.lastIndex) cursorX += scaledGap
                }
                rawW = cursorX + scaledPad
                rawH = scaledHeight + scaledPad * 2
            }
            return StitchLayoutPlan(
                canvasWidth = rawW.coerceAtLeast(1),
                canvasHeight = rawH.coerceAtLeast(1),
                placements = scaledPlacements,
                wasDownscaled = true,
            )
        }

        return StitchLayoutPlan(
            canvasWidth = rawW.coerceAtLeast(1),
            canvasHeight = rawH.coerceAtLeast(1),
            placements = placements,
            wasDownscaled = downscaled,
        )
    }
}
