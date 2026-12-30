package io.github.nrshafi.kerf.tools.textdiff

import java.util.Locale

object TextDiffEngine {
    private const val MAX_LCS_CELLS = 1_000_000L

    fun diff(
        original: String,
        modified: String,
        options: TextDiffOptions = TextDiffOptions(),
    ): TextDiffResult {
        val leftLines = splitLines(original)
        val rightLines = splitLines(modified)

        val leftKeys = leftLines.map { normalizeKey(it, options) }
        val rightKeys = rightLines.map { normalizeKey(it, options) }

        // O(N) common prefix & suffix trim.
        var prefix = 0
        while (prefix < leftKeys.size && prefix < rightKeys.size && leftKeys[prefix] == rightKeys[prefix]) {
            prefix++
        }
        var suffix = 0
        while (
            suffix < (leftKeys.size - prefix) &&
            suffix < (rightKeys.size - prefix) &&
            leftKeys[leftKeys.lastIndex - suffix] == rightKeys[rightKeys.lastIndex - suffix]
        ) {
            suffix++
        }

        val middleLeftEnd = leftLines.size - suffix
        val middleRightEnd = rightLines.size - suffix
        val m = (middleLeftEnd - prefix).coerceAtLeast(0)
        val n = (middleRightEnd - prefix).coerceAtLeast(0)

        val allLines = ArrayList<TextDiffLine>(leftLines.size + rightLines.size)
        for (i in 0 until prefix) {
            allLines.add(TextDiffLine(TextDiffLineKind.EQUAL, i + 1, i + 1, rightLines[i]))
        }

        val usedFallback: Boolean
        if (m == 0 && n == 0) {
            usedFallback = false
        } else if (m.toLong() * n.toLong() <= MAX_LCS_CELLS) {
            usedFallback = false
            computeLcsMiddle(leftLines, rightLines, leftKeys, rightKeys, prefix, m, n, allLines)
        } else {
            usedFallback = true
            computeLinearAnchoredMiddle(leftLines, rightLines, leftKeys, rightKeys, prefix, m, n, allLines)
        }

        for (i in 0 until suffix) {
            val lIdx = middleLeftEnd + i
            val rIdx = middleRightEnd + i
            allLines.add(TextDiffLine(TextDiffLineKind.EQUAL, lIdx + 1, rIdx + 1, rightLines[rIdx]))
        }

        var added = 0
        var removed = 0
        var equal = 0
        for (line in allLines) {
            when (line.kind) {
                TextDiffLineKind.ADDED -> added++
                TextDiffLineKind.REMOVED -> removed++
                TextDiffLineKind.EQUAL -> equal++
            }
        }

        return TextDiffResult(
            lines = allLines,
            addedLines = added,
            removedLines = removed,
            equalLines = equal,
            unifiedDiff = buildUnifiedDiff(allLines),
            usedFallbackDiff = usedFallback,
        )
    }

    private fun computeLcsMiddle(
        leftLines: List<String>,
        rightLines: List<String>,
        leftKeys: List<String>,
        rightKeys: List<String>,
        offset: Int,
        m: Int,
        n: Int,
        out: MutableList<TextDiffLine>,
    ) {
        val cols = n + 1
        val dp = IntArray((m + 1) * cols)
        for (i in m - 1 downTo 0) {
            val lk = leftKeys[offset + i]
            val row = i * cols
            val nextRow = (i + 1) * cols
            for (j in n - 1 downTo 0) {
                dp[row + j] = if (lk == rightKeys[offset + j]) {
                    dp[nextRow + j + 1] + 1
                } else {
                    maxOf(dp[nextRow + j], dp[row + j + 1])
                }
            }
        }
        var i = 0
        var j = 0
        while (i < m && j < n) {
            if (leftKeys[offset + i] == rightKeys[offset + j]) {
                out.add(TextDiffLine(TextDiffLineKind.EQUAL, offset + i + 1, offset + j + 1, rightLines[offset + j]))
                i++
                j++
            } else if (dp[(i + 1) * cols + j] >= dp[i * cols + j + 1]) {
                out.add(TextDiffLine(TextDiffLineKind.REMOVED, offset + i + 1, null, leftLines[offset + i]))
                i++
            } else {
                out.add(TextDiffLine(TextDiffLineKind.ADDED, null, offset + j + 1, rightLines[offset + j]))
                j++
            }
        }
        while (i < m) {
            out.add(TextDiffLine(TextDiffLineKind.REMOVED, offset + i + 1, null, leftLines[offset + i]))
            i++
        }
        while (j < n) {
            out.add(TextDiffLine(TextDiffLineKind.ADDED, null, offset + j + 1, rightLines[offset + j]))
            j++
        }
    }

    private fun computeLinearAnchoredMiddle(
        leftLines: List<String>,
        rightLines: List<String>,
        leftKeys: List<String>,
        rightKeys: List<String>,
        offset: Int,
        m: Int,
        n: Int,
        out: MutableList<TextDiffLine>,
    ) {
        // Hash-indexed forward anchor matching to keep large diffs linear and OOM-safe.
        val rightPositions = HashMap<String, ArrayDeque<Int>>()
        for (j in 0 until n) {
            rightPositions.getOrPut(rightKeys[offset + j]) { ArrayDeque() }.addLast(j)
        }
        var i = 0
        var j = 0
        while (i < m && j < n) {
            val lk = leftKeys[offset + i]
            val rk = rightKeys[offset + j]
            if (lk == rk) {
                out.add(TextDiffLine(TextDiffLineKind.EQUAL, offset + i + 1, offset + j + 1, rightLines[offset + j]))
                i++
                j++
                continue
            }
            val queue = rightPositions[lk]
            while (queue != null && queue.isNotEmpty() && queue.first() < j) {
                queue.removeFirst()
            }
            val nextMatchInRight = queue?.firstOrNull()
            if (nextMatchInRight != null && (nextMatchInRight - j) <= 32) {
                while (j < nextMatchInRight) {
                    out.add(TextDiffLine(TextDiffLineKind.ADDED, null, offset + j + 1, rightLines[offset + j]))
                    j++
                }
            } else {
                out.add(TextDiffLine(TextDiffLineKind.REMOVED, offset + i + 1, null, leftLines[offset + i]))
                i++
            }
        }
        while (i < m) {
            out.add(TextDiffLine(TextDiffLineKind.REMOVED, offset + i + 1, null, leftLines[offset + i]))
            i++
        }
        while (j < n) {
            out.add(TextDiffLine(TextDiffLineKind.ADDED, null, offset + j + 1, rightLines[offset + j]))
            j++
        }
    }

    private fun buildUnifiedDiff(lines: List<TextDiffLine>, contextLines: Int = 3): String {
        val changedIndices = lines.indices.filter { lines[it].kind != TextDiffLineKind.EQUAL }
        if (changedIndices.isEmpty()) return "--- Original\n+++ Modified\n(No differences)"

        val ranges = mutableListOf<IntRange>()
        for (idx in changedIndices) {
            val start = (idx - contextLines).coerceAtLeast(0)
            val end = (idx + contextLines).coerceAtMost(lines.lastIndex)
            if (ranges.isEmpty() || start > ranges.last().last + 1) {
                ranges.add(start..end)
            } else {
                val prev = ranges.removeAt(ranges.lastIndex)
                ranges.add(prev.first..maxOf(prev.last, end))
            }
        }

        return buildString {
            appendLine("--- Original")
            appendLine("+++ Modified")
            for (range in ranges) {
                val slice = lines.subList(range.first, range.last + 1)
                val leftStart = slice.firstNotNullOfOrNull { it.leftLineNumber } ?: 1
                val rightStart = slice.firstNotNullOfOrNull { it.rightLineNumber } ?: 1
                val leftCount = slice.count { it.kind != TextDiffLineKind.ADDED }
                val rightCount = slice.count { it.kind != TextDiffLineKind.REMOVED }
                appendLine("@@ -$leftStart,$leftCount +$rightStart,$rightCount @@")
                for (line in slice) {
                    val prefix = when (line.kind) {
                        TextDiffLineKind.EQUAL -> " "
                        TextDiffLineKind.ADDED -> "+"
                        TextDiffLineKind.REMOVED -> "-"
                    }
                    append(prefix).appendLine(line.text)
                }
            }
        }.trimEnd()
    }

    private fun splitLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        return text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    }

    private fun normalizeKey(line: String, options: TextDiffOptions): String {
        var result = line
        if (options.ignoreWhitespace) {
            result = result.trim().replace(Regex("\\s+"), " ")
        }
        if (options.ignoreCase) {
            result = result.lowercase(Locale.ROOT)
        }
        return result
    }
}
