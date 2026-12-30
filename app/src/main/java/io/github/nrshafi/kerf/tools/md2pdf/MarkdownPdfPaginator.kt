package io.github.nrshafi.kerf.tools.md2pdf

import kotlin.math.floor

object MarkdownPdfPaginator {
    const val FOOTER_RESERVED_PT = 24f

    fun paginate(
        blocks: List<MdBlock>,
        pageSize: MarkdownPageSize,
        fontScale: MarkdownFontScale,
        marginPt: Float = 48f,
    ): List<PdfPagePlan> {
        val usableWidth = (pageSize.widthPt - marginPt * 2f).coerceAtLeast(120f)
        val maxY = (pageSize.heightPt - marginPt - FOOTER_RESERVED_PT).coerceAtLeast(marginPt + 60f)
        val bodyPt = fontScale.bodySizePt

        val pages = mutableListOf<MutableList<PdfDrawnLine>>()
        var currentPage = mutableListOf<PdfDrawnLine>()
        pages.add(currentPage)
        var cursorY = marginPt

        fun newPage() {
            currentPage = mutableListOf()
            pages.add(currentPage)
            cursorY = marginPt
        }

        fun ensureSpace(lineHeight: Float) {
            if (cursorY + lineHeight > maxY && currentPage.isNotEmpty()) {
                newPage()
            }
        }

        for (block in blocks) {
            when (block) {
                is MdBlock.Heading -> {
                    val sizePt = when (block.level) {
                        1 -> bodyPt * 1.75f
                        2 -> bodyPt * 1.4f
                        else -> bodyPt * 1.18f
                    }
                    val lineHeight = sizePt * 1.3f
                    if (currentPage.isNotEmpty()) cursorY += bodyPt * 0.65f
                    val wrapped = wrapText(block.text, usableWidth, sizePt, isMono = false)
                    for (line in wrapped) {
                        ensureSpace(lineHeight)
                        currentPage.add(
                            PdfDrawnLine(
                                text = line,
                                xPt = marginPt,
                                yPt = cursorY + sizePt,
                                fontSizePt = sizePt,
                                isBold = true,
                                isMono = false,
                                isQuote = false,
                            ),
                        )
                        cursorY += lineHeight
                    }
                    cursorY += bodyPt * 0.35f
                }

                is MdBlock.Paragraph -> {
                    val lineHeight = bodyPt * 1.42f
                    val wrapped = wrapText(block.text, usableWidth, bodyPt, isMono = false)
                    for (line in wrapped) {
                        ensureSpace(lineHeight)
                        currentPage.add(
                            PdfDrawnLine(
                                text = line,
                                xPt = marginPt,
                                yPt = cursorY + bodyPt,
                                fontSizePt = bodyPt,
                                isBold = false,
                                isMono = false,
                                isQuote = false,
                            ),
                        )
                        cursorY += lineHeight
                    }
                    cursorY += bodyPt * 0.55f
                }

                is MdBlock.BulletItem -> {
                    val indent = 14f
                    val lineHeight = bodyPt * 1.4f
                    val wrapped = wrapText(block.text, usableWidth - indent, bodyPt, isMono = false)
                    wrapped.forEachIndexed { idx, line ->
                        ensureSpace(lineHeight)
                        val prefix = if (idx == 0) "• " else "  "
                        currentPage.add(
                            PdfDrawnLine(
                                text = prefix + line,
                                xPt = marginPt + 4f,
                                yPt = cursorY + bodyPt,
                                fontSizePt = bodyPt,
                                isBold = false,
                                isMono = false,
                                isQuote = false,
                            ),
                        )
                        cursorY += lineHeight
                    }
                    cursorY += bodyPt * 0.25f
                }

                is MdBlock.NumberedItem -> {
                    val indent = 20f
                    val lineHeight = bodyPt * 1.4f
                    val marker = "${block.number}. "
                    val spacer = " ".repeat(marker.length)
                    val wrapped = wrapText(block.text, usableWidth - indent, bodyPt, isMono = false)
                    wrapped.forEachIndexed { idx, line ->
                        ensureSpace(lineHeight)
                        currentPage.add(
                            PdfDrawnLine(
                                text = (if (idx == 0) marker else spacer) + line,
                                xPt = marginPt + 2f,
                                yPt = cursorY + bodyPt,
                                fontSizePt = bodyPt,
                                isBold = false,
                                isMono = false,
                                isQuote = false,
                            ),
                        )
                        cursorY += lineHeight
                    }
                    cursorY += bodyPt * 0.25f
                }

                is MdBlock.Blockquote -> {
                    val indent = 16f
                    val lineHeight = bodyPt * 1.4f
                    val wrapped = wrapText(block.text, usableWidth - indent, bodyPt, isMono = false)
                    for (line in wrapped) {
                        ensureSpace(lineHeight)
                        currentPage.add(
                            PdfDrawnLine(
                                text = line,
                                xPt = marginPt + indent,
                                yPt = cursorY + bodyPt,
                                fontSizePt = bodyPt,
                                isBold = false,
                                isMono = false,
                                isQuote = true,
                            ),
                        )
                        cursorY += lineHeight
                    }
                    cursorY += bodyPt * 0.5f
                }

                is MdBlock.CodeBlock -> {
                    val monoPt = (bodyPt * 0.86f).coerceAtLeast(8f)
                    val lineHeight = monoPt * 1.38f
                    val codeLines = mutableListOf<String>()
                    val innerWidth = usableWidth - 16f
                    if (block.lines.isEmpty()) {
                        codeLines.add("")
                    } else {
                        for (raw in block.lines) {
                            val expanded = raw.replace("\t", "    ")
                            if (expanded.isEmpty()) {
                                codeLines.add("")
                            } else {
                                codeLines.addAll(wrapText(expanded, innerWidth, monoPt, isMono = true))
                            }
                        }
                    }
                    cursorY += 4f
                    codeLines.forEachIndexed { idx, line ->
                        ensureSpace(lineHeight)
                        currentPage.add(
                            PdfDrawnLine(
                                text = line,
                                xPt = marginPt + 8f,
                                yPt = cursorY + monoPt,
                                fontSizePt = monoPt,
                                isBold = false,
                                isMono = true,
                                isQuote = false,
                                isCodeBgStart = idx == 0,
                                isCodeBgEnd = idx == codeLines.lastIndex,
                            ),
                        )
                        cursorY += lineHeight
                    }
                    cursorY += bodyPt * 0.65f
                }

                is MdBlock.HorizontalRule -> {
                    ensureSpace(16f)
                    cursorY += 6f
                    currentPage.add(
                        PdfDrawnLine(
                            text = "",
                            xPt = marginPt,
                            yPt = cursorY,
                            fontSizePt = bodyPt,
                            isBold = false,
                            isMono = false,
                            isQuote = false,
                            isRule = true,
                        ),
                    )
                    cursorY += 10f
                }
            }
        }

        return pages.mapIndexed { idx, list ->
            PdfPagePlan(pageNumber = idx + 1, lines = list)
        }
    }

    fun wrapText(
        text: String,
        maxWidthPt: Float,
        fontSizePt: Float,
        isMono: Boolean,
    ): List<String> {
        val avgCharWidth = fontSizePt * (if (isMono) 0.60f else 0.54f)
        val maxChars = floor((maxWidthPt / avgCharWidth).toDouble()).toInt().coerceAtLeast(8)
        if (text.length <= maxChars) return listOf(text)

        val result = mutableListOf<String>()
        if (isMono) {
            var pos = 0
            while (pos < text.length) {
                val end = (pos + maxChars).coerceAtMost(text.length)
                result.add(text.substring(pos, end))
                pos = end
            }
            return result
        }

        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf("")
        val current = StringBuilder()
        for (word in words) {
            if (word.length > maxChars) {
                if (current.isNotEmpty()) {
                    result.add(current.toString())
                    current.clear()
                }
                var pos = 0
                while (pos < word.length) {
                    val end = (pos + maxChars).coerceAtMost(word.length)
                    result.add(word.substring(pos, end))
                    pos = end
                }
                continue
            }
            if (current.isEmpty()) {
                current.append(word)
            } else if (current.length + 1 + word.length <= maxChars) {
                current.append(' ').append(word)
            } else {
                result.add(current.toString())
                current.clear()
                current.append(word)
            }
        }
        if (current.isNotEmpty()) {
            result.add(current.toString())
        }
        return result
    }
}
