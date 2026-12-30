package io.github.nrshafi.kerf.tools.redact

import kotlin.math.max
import kotlin.math.min

object RedactionMath {
    private const val MIN_NORMALIZED_SIDE = 0.01f

    fun normalizeDragRect(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        canvasWidth: Float,
        canvasHeight: Float,
    ): NormalizedRect? {
        if (canvasWidth <= 0f || canvasHeight <= 0f) return null
        val left = (min(startX, endX) / canvasWidth).coerceIn(0f, 1f)
        val right = (max(startX, endX) / canvasWidth).coerceIn(0f, 1f)
        val top = (min(startY, endY) / canvasHeight).coerceIn(0f, 1f)
        val bottom = (max(startY, endY) / canvasHeight).coerceIn(0f, 1f)
        if ((right - left) < MIN_NORMALIZED_SIDE || (bottom - top) < MIN_NORMALIZED_SIDE) {
            return null
        }
        return NormalizedRect(left = left, top = top, right = right, bottom = bottom)
    }

    fun solidFillRegion(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        argb: Int = 0xFF000000.toInt(),
    ) {
        val x0 = left.coerceIn(0, imgW)
        val x1 = right.coerceIn(0, imgW)
        val y0 = top.coerceIn(0, imgH)
        val y1 = bottom.coerceIn(0, imgH)
        if (x0 >= x1 || y0 >= y1) return
        for (y in y0 until y1) {
            val rowOffset = y * imgW
            for (x in x0 until x1) {
                pixels[rowOffset + x] = argb
            }
        }
    }

    fun pixelateRegion(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        blockSize: Int,
    ) {
        val x0 = left.coerceIn(0, imgW)
        val x1 = right.coerceIn(0, imgW)
        val y0 = top.coerceIn(0, imgH)
        val y1 = bottom.coerceIn(0, imgH)
        val step = blockSize.coerceAtLeast(2)
        if (x0 >= x1 || y0 >= y1) return

        var by = y0
        while (by < y1) {
            val endY = min(by + step, y1)
            var bx = x0
            while (bx < x1) {
                val endX = min(bx + step, x1)
                var sumA = 0L
                var sumR = 0L
                var sumG = 0L
                var sumB = 0L
                var count = 0L
                for (y in by until endY) {
                    val rowOffset = y * imgW
                    for (x in bx until endX) {
                        val c = pixels[rowOffset + x]
                        sumA += (c ushr 24) and 0xFF
                        sumR += (c ushr 16) and 0xFF
                        sumG += (c ushr 8) and 0xFF
                        sumB += c and 0xFF
                        count++
                    }
                }
                if (count > 0L) {
                    val avg = ((sumA / count).toInt() shl 24) or
                        ((sumR / count).toInt() shl 16) or
                        ((sumG / count).toInt() shl 8) or
                        (sumB / count).toInt()
                    for (y in by until endY) {
                        val rowOffset = y * imgW
                        for (x in bx until endX) {
                            pixels[rowOffset + x] = avg
                        }
                    }
                }
                bx += step
            }
            by += step
        }
    }

    /**
     * Multi-pass separable horizontal + vertical box blur confined strictly to [left..right, top..bottom].
     */
    fun boxBlurRegion(
        pixels: IntArray,
        imgW: Int,
        imgH: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        radius: Int,
        passes: Int = 3,
    ) {
        val x0 = left.coerceIn(0, imgW)
        val x1 = right.coerceIn(0, imgW)
        val y0 = top.coerceIn(0, imgH)
        val y1 = bottom.coerceIn(0, imgH)
        val rw = x1 - x0
        val rh = y1 - y0
        val r = radius.coerceAtLeast(1)
        if (rw <= 1 || rh <= 1) return

        val temp = IntArray(rw * rh)
        repeat(passes.coerceIn(1, 5)) {
            // Horizontal pass -> temp
            for (y in 0 until rh) {
                val srcRow = (y0 + y) * imgW
                val dstRow = y * rw
                for (x in 0 until rw) {
                    var sumA = 0
                    var sumR = 0
                    var sumG = 0
                    var sumB = 0
                    var count = 0
                    val kStart = max(0, x - r)
                    val kEnd = min(rw - 1, x + r)
                    for (kx in kStart..kEnd) {
                        val c = pixels[srcRow + x0 + kx]
                        sumA += (c ushr 24) and 0xFF
                        sumR += (c ushr 16) and 0xFF
                        sumG += (c ushr 8) and 0xFF
                        sumB += c and 0xFF
                        count++
                    }
                    temp[dstRow + x] = ((sumA / count) shl 24) or
                        ((sumR / count) shl 16) or
                        ((sumG / count) shl 8) or
                        (sumB / count)
                }
            }
            // Vertical pass -> pixels
            for (x in 0 until rw) {
                for (y in 0 until rh) {
                    var sumA = 0
                    var sumR = 0
                    var sumG = 0
                    var sumB = 0
                    var count = 0
                    val kStart = max(0, y - r)
                    val kEnd = min(rh - 1, y + r)
                    for (ky in kStart..kEnd) {
                        val c = temp[ky * rw + x]
                        sumA += (c ushr 24) and 0xFF
                        sumR += (c ushr 16) and 0xFF
                        sumG += (c ushr 8) and 0xFF
                        sumB += c and 0xFF
                        count++
                    }
                    pixels[(y0 + y) * imgW + (x0 + x)] = ((sumA / count) shl 24) or
                        ((sumR / count) shl 16) or
                        ((sumG / count) shl 8) or
                        (sumB / count)
                }
            }
        }
    }
}
