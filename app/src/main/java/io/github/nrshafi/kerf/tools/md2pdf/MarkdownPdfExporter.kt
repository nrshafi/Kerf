package io.github.nrshafi.kerf.tools.md2pdf

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.nio.file.Files
import java.nio.file.Path

class MarkdownPdfExporter {
    fun export(
        markdown: String,
        fileNameStem: String,
        pageSize: MarkdownPageSize,
        fontScale: MarkdownFontScale,
        outputDir: Path,
        marginPt: Float = 48f,
    ): MarkdownPdfExportResult {
        val blocks = MarkdownParser.parse(markdown)
        val pages = MarkdownPdfPaginator.paginate(blocks, pageSize, fontScale, marginPt)
        val document = PdfDocument()
        val totalPages = pages.size

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(28, 32, 36) }
        val quotePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(80, 92, 106) }
        val quoteBarPaint = Paint().apply { color = Color.rgb(120, 144, 170) }
        val codeBgPaint = Paint().apply { color = Color.rgb(241, 243, 246) }
        val rulePaint = Paint().apply {
            color = Color.rgb(200, 206, 214)
            strokeWidth = 1f
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 118, 128)
            textSize = 9f
            textAlign = Paint.Align.CENTER
        }

        try {
            for (plan in pages) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageSize.widthPt, pageSize.heightPt, plan.pageNumber).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                for (line in plan.lines) {
                    if (line.isRule) {
                        canvas.drawLine(marginPt, line.yPt, pageSize.widthPt - marginPt, line.yPt, rulePaint)
                        continue
                    }
                    if (line.isMono) {
                        val top = line.yPt - line.fontSizePt - 1.5f
                        val bottom = line.yPt + line.fontSizePt * 0.45f + (if (line.isCodeBgEnd) 3f else 0f)
                        canvas.drawRect(marginPt, top, pageSize.widthPt - marginPt, bottom, codeBgPaint)
                    }
                    if (line.isQuote) {
                        canvas.drawRect(
                            marginPt + 4f,
                            line.yPt - line.fontSizePt,
                            marginPt + 7f,
                            line.yPt + line.fontSizePt * 0.35f,
                            quoteBarPaint,
                        )
                    }
                    val paint = if (line.isQuote) quotePaint else textPaint
                    paint.textSize = line.fontSizePt
                    paint.typeface = when {
                        line.isMono -> Typeface.MONOSPACE
                        line.isBold -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        else -> Typeface.SANS_SERIF
                    }
                    canvas.drawText(line.text, line.xPt, line.yPt, paint)
                }

                canvas.drawText(
                    "Page ${plan.pageNumber} of $totalPages",
                    pageSize.widthPt / 2f,
                    pageSize.heightPt - marginPt / 2f,
                    footerPaint,
                )
                document.finishPage(page)
            }

            Files.createDirectories(outputDir)
            val safeStem = fileNameStem
                .trim()
                .removeSuffix(".pdf")
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('_')
                .take(48)
                .ifEmpty { "document" }
            val target = SafeFileOps.resolveUniquePath(outputDir, "$safeStem.pdf")
            Files.newOutputStream(target).use { out ->
                document.writeTo(out)
            }
            return MarkdownPdfExportResult(
                outputPath = target.toString(),
                pageCount = totalPages,
                sizeBytes = Files.size(target),
            )
        } finally {
            document.close()
        }
    }
}
