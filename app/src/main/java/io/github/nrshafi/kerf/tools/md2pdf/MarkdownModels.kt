package io.github.nrshafi.kerf.tools.md2pdf

enum class MarkdownPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    A4("A4", 595, 842),
    LETTER("Letter", 612, 792),
}

enum class MarkdownFontScale(val label: String, val bodySizePt: Float) {
    COMPACT("Compact", 10f),
    STANDARD("Standard", 11.5f),
    LARGE("Large", 13.5f),
}

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class BulletItem(val text: String) : MdBlock
    data class NumberedItem(val number: Int, val text: String) : MdBlock
    data class Blockquote(val text: String) : MdBlock
    data class CodeBlock(val language: String, val lines: List<String>) : MdBlock
    data object HorizontalRule : MdBlock
}

data class PdfDrawnLine(
    val text: String,
    val xPt: Float,
    val yPt: Float,
    val fontSizePt: Float,
    val isBold: Boolean,
    val isMono: Boolean,
    val isQuote: Boolean,
    val isCodeBgStart: Boolean = false,
    val isCodeBgEnd: Boolean = false,
    val isRule: Boolean = false,
)

data class PdfPagePlan(
    val pageNumber: Int,
    val lines: List<PdfDrawnLine>,
)

data class MarkdownPdfExportResult(
    val outputPath: String,
    val pageCount: Int,
    val sizeBytes: Long,
)

data class MarkdownToPdfUiState(
    val markdownText: String = DEFAULT_SAMPLE_MARKDOWN,
    val fileNameStem: String = "document",
    val pageSize: MarkdownPageSize = MarkdownPageSize.A4,
    val fontScale: MarkdownFontScale = MarkdownFontScale.STANDARD,
    val previewMode: Boolean = false,
    val isExporting: Boolean = false,
    val lastExport: MarkdownPdfExportResult? = null,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val parsedBlocks: List<MdBlock>
        get() = MarkdownParser.parse(markdownText)

    val estimatedPages: Int
        get() = MarkdownPdfPaginator.paginate(parsedBlocks, pageSize, fontScale).size

    companion object {
        const val DEFAULT_SAMPLE_MARKDOWN =
            "# Kerf Notes\n\n" +
                "Export clean, printable PDFs **100% offline** with zero cloud upload.\n\n" +
                "## Highlights\n" +
                "- Headings, paragraphs, bullets, and numbered lists\n" +
                "- Blockquotes and fenced code blocks\n" +
                "- Inline links like [Kerf](https://example.org)\n\n" +
                "> Everything stays on your device.\n\n" +
                "```kotlin\nfun greet(name: String) = \"Hello, \$name\"\n```"
    }
}
