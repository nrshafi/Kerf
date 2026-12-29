package io.github.nrshafi.kerf.tools.treemap

import kotlin.math.max

/**
 * Pure Kotlin Bruls-Huizing-van Wijk squarified treemap layout producing normalized 0f..1f rects.
 */
object SquarifiedTreemapLayout {
    const val DEFAULT_MAX_TILES = 24
    const val OTHER_NODE_PATH = "__kerf_synthetic_other__"

    fun layout(
        children: List<StorageNode>,
        maxTiles: Int = DEFAULT_MAX_TILES,
        aspectRatioHint: Float = 1.15f,
    ): List<TreemapRect> {
        val positive = children
            .filter { it.sizeBytes > 0L }
            .sortedByDescending { it.sizeBytes }
        if (positive.isEmpty()) return emptyList()

        val displayNodes = collapseTail(positive, maxTiles)
        val totalBytes = displayNodes.sumOf { it.sizeBytes.toDouble() }
        if (totalBytes <= 0.0) return emptyList()

        val canvasW = aspectRatioHint.coerceAtLeast(0.25f).toDouble()
        val canvasH = 1.0
        val totalArea = canvasW * canvasH

        val weighted = displayNodes.map { node ->
            WeightedNode(node = node, area = (node.sizeBytes.toDouble() / totalBytes) * totalArea)
        }

        val rawRects = ArrayList<RawRect>(weighted.size)
        squarify(
            items = weighted,
            currentRow = mutableListOf(),
            x = 0.0,
            y = 0.0,
            w = canvasW,
            h = canvasH,
            out = rawRects,
        )

        return rawRects.map { rect ->
            TreemapRect(
                node = rect.node,
                left = (rect.x / canvasW).toFloat().coerceIn(0f, 1f),
                top = (rect.y / canvasH).toFloat().coerceIn(0f, 1f),
                right = ((rect.x + rect.w) / canvasW).toFloat().coerceIn(0f, 1f),
                bottom = ((rect.y + rect.h) / canvasH).toFloat().coerceIn(0f, 1f),
            )
        }
    }

    private fun collapseTail(sorted: List<StorageNode>, maxTiles: Int): List<StorageNode> {
        if (maxTiles <= 0 || sorted.size <= maxTiles) return sorted
        val keepCount = (maxTiles - 1).coerceAtLeast(1)
        val head = sorted.take(keepCount)
        val tail = sorted.drop(keepCount)
        val otherBytes = tail.sumOf { it.sizeBytes }
        val otherFiles = tail.sumOf { it.fileCount.coerceAtLeast(1) }
        val syntheticOther = StorageNode(
            path = OTHER_NODE_PATH,
            name = "Other (${tail.size} items)",
            sizeBytes = otherBytes,
            isDirectory = false,
            fileCount = otherFiles,
            lastModifiedMillis = 0L,
            extension = "",
            isSyntheticOther = true,
        )
        return (head + syntheticOther).sortedByDescending { it.sizeBytes }
    }

    private fun squarify(
        items: List<WeightedNode>,
        currentRow: MutableList<WeightedNode>,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        out: MutableList<RawRect>,
    ) {
        if (items.isEmpty()) {
            if (currentRow.isNotEmpty()) {
                layoutRow(currentRow, x, y, w, h, out)
            }
            return
        }

        val side = minOf(w, h)
        if (side <= 0.0) return

        val candidate = items.first()
        if (currentRow.isEmpty() ||
            worstRatio(currentRow + candidate, side) <= worstRatio(currentRow, side)
        ) {
            currentRow.add(candidate)
            squarify(items.drop(1), currentRow, x, y, w, h, out)
        } else {
            val remainder = layoutRow(currentRow, x, y, w, h, out)
            squarify(
                items = items,
                currentRow = mutableListOf(),
                x = remainder.x,
                y = remainder.y,
                w = remainder.w,
                h = remainder.h,
                out = out,
            )
        }
    }

    private fun worstRatio(row: List<WeightedNode>, sideLength: Double): Double {
        if (row.isEmpty() || sideLength <= 0.0) return Double.POSITIVE_INFINITY
        val sum = row.sumOf { it.area }
        val maxArea = row.maxOf { it.area }
        val minArea = row.minOf { it.area }
        if (sum <= 0.0 || minArea <= 0.0) return Double.POSITIVE_INFINITY
        val s2 = sideLength * sideLength
        val sum2 = sum * sum
        return max((s2 * maxArea) / sum2, sum2 / (s2 * minArea))
    }

    private fun layoutRow(
        row: List<WeightedNode>,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        out: MutableList<RawRect>,
    ): Bounds {
        val rowArea = row.sumOf { it.area }
        if (rowArea <= 0.0 || w <= 0.0 || h <= 0.0) {
            return Bounds(x, y, w, h)
        }

        val verticalStack = w <= h
        return if (verticalStack) {
            // Fill horizontal strip of full width w at the top
            val stripHeight = (rowArea / w).coerceAtMost(h)
            var cursorX = x
            val remainingRight = x + w
            row.forEachIndexed { idx, item ->
                val itemW = if (idx == row.lastIndex) {
                    (remainingRight - cursorX).coerceAtLeast(0.0)
                } else {
                    (item.area / stripHeight).coerceAtLeast(0.0)
                }
                out.add(RawRect(item.node, cursorX, y, itemW, stripHeight))
                cursorX += itemW
            }
            Bounds(x, y + stripHeight, w, (h - stripHeight).coerceAtLeast(0.0))
        } else {
            // Fill vertical strip of full height h on the left
            val stripWidth = (rowArea / h).coerceAtMost(w)
            var cursorY = y
            val remainingBottom = y + h
            row.forEachIndexed { idx, item ->
                val itemH = if (idx == row.lastIndex) {
                    (remainingBottom - cursorY).coerceAtLeast(0.0)
                } else {
                    (item.area / stripWidth).coerceAtLeast(0.0)
                }
                out.add(RawRect(item.node, x, cursorY, stripWidth, itemH))
                cursorY += itemH
            }
            Bounds(x + stripWidth, y, (w - stripWidth).coerceAtLeast(0.0), h)
        }
    }

    private data class WeightedNode(val node: StorageNode, val area: Double)
    private data class RawRect(val node: StorageNode, val x: Double, val y: Double, val w: Double, val h: Double)
    private data class Bounds(val x: Double, val y: Double, val w: Double, val h: Double)
}
