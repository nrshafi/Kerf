package io.github.nrshafi.kerf.tools.pdfrender

import kotlin.math.max
import kotlin.math.roundToInt

object PdfPageRangeParser {
    const val MAX_RENDER_SIDE_PX: Int = 4096

    /**
     * Parses 1-based page selections (e.g. "1, 3, 5-8") into deduplicated sorted 0-based page indices.
     * Blank input selects all pages [0, totalPages).
     */
    fun parsePageSelection(spec: String, totalPages: Int): Result<List<Int>> {
        if (totalPages <= 0) return Result.failure(IllegalArgumentException("PDF has no pages"))
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return Result.success((0 until totalPages).toList())

        val selected = sortedSetOf<Int>()
        val tokens = trimmed.split(',')
        for (rawToken in tokens) {
            val token = rawToken.trim()
            if (token.isEmpty()) continue
            if (token.contains('-')) {
                val parts = token.split('-')
                if (parts.size != 2) {
                    return Result.failure(IllegalArgumentException("Invalid range: '$token'"))
                }
                val start = parts[0].trim().toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page number in '$token'"))
                val end = parts[1].trim().toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page number in '$token'"))
                if (start > end) {
                    return Result.failure(IllegalArgumentException("Reversed range: '$token'"))
                }
                if (start < 1 || end > totalPages) {
                    return Result.failure(IllegalArgumentException("Page range '$token' exceeds 1..$totalPages"))
                }
                for (p in start..end) selected.add(p - 1)
            } else {
                val page = token.toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page number: '$token'"))
                if (page < 1 || page > totalPages) {
                    return Result.failure(IllegalArgumentException("Page $page exceeds 1..$totalPages"))
                }
                selected.add(page - 1)
            }
        }
        return if (selected.isEmpty()) {
            Result.failure(IllegalArgumentException("No pages selected"))
        } else {
            Result.success(selected.toList())
        }
    }

    fun computeRenderDimensions(pageWidth: Int, pageHeight: Int, scaleFactor: Float): Pair<Int, Int> {
        val safeW = pageWidth.coerceAtLeast(1)
        val safeH = pageHeight.coerceAtLeast(1)
        var targetW = safeW * scaleFactor.coerceAtLeast(0.5f)
        var targetH = safeH * scaleFactor.coerceAtLeast(0.5f)
        val maxSide = max(targetW, targetH)
        if (maxSide > MAX_RENDER_SIDE_PX) {
            val clamp = MAX_RENDER_SIDE_PX.toFloat() / maxSide
            targetW *= clamp
            targetH *= clamp
        }
        return targetW.roundToInt().coerceAtLeast(1) to targetH.roundToInt().coerceAtLeast(1)
    }
}
