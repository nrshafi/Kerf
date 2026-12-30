package io.github.nrshafi.kerf.tools.md2pdf

object MarkdownParser {
    private val headingRegex = Regex("^(#{1,6})\\s+(.*)$")
    private val bulletRegex = Regex("^[-*+]\\s+(.*)$")
    private val numberedRegex = Regex("^(\\d+)\\.\\s+(.*)$")
    private val ruleRegex = Regex("^(\\s*([-*_])\\s*){3,}$")
    private val linkRegex = Regex("\\[([^\\]]+)]\\(([^)]+)\\)")
    private val boldItalicRegex = Regex("\\*\\*\\*(.+?)\\*\\*\\*")
    private val boldRegex = Regex("\\*\\*(.+?)\\*\\*|__(.+?)__")
    private val italicRegex = Regex("(?<!\\*)\\*([^*\n]+)\\*(?!\\*)|(?<!_)_([^_\n]+)_(?!_)")
    private val inlineCodeRegex = Regex("`([^`]+)`")

    fun parse(markdown: String): List<MdBlock> {
        val normalized = markdown.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalized.split('\n')
        val blocks = mutableListOf<MdBlock>()
        val paragraphBuf = mutableListOf<String>()
        val quoteBuf = mutableListOf<String>()
        var inCode = false
        var codeLang = ""
        val codeLines = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphBuf.isNotEmpty()) {
                val joined = paragraphBuf.joinToString(" ") { it.trim() }.trim()
                if (joined.isNotEmpty()) {
                    blocks.add(MdBlock.Paragraph(normalizeInline(joined)))
                }
                paragraphBuf.clear()
            }
        }

        fun flushQuote() {
            if (quoteBuf.isNotEmpty()) {
                val joined = quoteBuf.joinToString(" ") { it.trim() }.trim()
                if (joined.isNotEmpty()) {
                    blocks.add(MdBlock.Blockquote(normalizeInline(joined)))
                }
                quoteBuf.clear()
            }
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                if (inCode) {
                    blocks.add(MdBlock.CodeBlock(codeLang, codeLines.toList()))
                    codeLines.clear()
                    codeLang = ""
                    inCode = false
                } else {
                    flushParagraph()
                    flushQuote()
                    codeLang = trimmed.removePrefix("```").trim()
                    inCode = true
                }
                continue
            }

            if (inCode) {
                codeLines.add(rawLine)
                continue
            }

            if (trimmed.isEmpty()) {
                flushParagraph()
                flushQuote()
                continue
            }

            if (ruleRegex.matches(trimmed)) {
                flushParagraph()
                flushQuote()
                blocks.add(MdBlock.HorizontalRule)
                continue
            }

            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                flushQuote()
                val level = headingMatch.groupValues[1].length.coerceIn(1, 3)
                blocks.add(MdBlock.Heading(level, normalizeInline(headingMatch.groupValues[2].trim())))
                continue
            }

            if (trimmed.startsWith(">")) {
                flushParagraph()
                quoteBuf.add(trimmed.removePrefix(">").trim())
                continue
            }

            val bulletMatch = bulletRegex.matchEntire(trimmed)
            if (bulletMatch != null) {
                flushParagraph()
                flushQuote()
                blocks.add(MdBlock.BulletItem(normalizeInline(bulletMatch.groupValues[1].trim())))
                continue
            }

            val numMatch = numberedRegex.matchEntire(trimmed)
            if (numMatch != null) {
                flushParagraph()
                flushQuote()
                val number = numMatch.groupValues[1].toIntOrNull() ?: 1
                blocks.add(MdBlock.NumberedItem(number, normalizeInline(numMatch.groupValues[2].trim())))
                continue
            }

            flushQuote()
            paragraphBuf.add(trimmed)
        }

        if (inCode) {
            blocks.add(MdBlock.CodeBlock(codeLang, codeLines.toList()))
        }
        flushParagraph()
        flushQuote()
        return blocks
    }

    fun normalizeInline(text: String): String {
        var result = text
        result = linkRegex.replace(result) { match ->
            val label = match.groupValues[1]
            val url = match.groupValues[2]
            if (label == url) label else "$label ($url)"
        }
        result = boldItalicRegex.replace(result) { it.groupValues[1] }
        result = boldRegex.replace(result) { match ->
            match.groupValues[1].ifEmpty { match.groupValues[2] }
        }
        result = italicRegex.replace(result) { match ->
            match.groupValues[1].ifEmpty { match.groupValues[2] }
        }
        result = inlineCodeRegex.replace(result) { it.groupValues[1] }
        return result
    }
}
