package io.github.nrshafi.kerf.tools.md2pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownPdfPaginatorTest {
    @Test
    fun parsesBlocksAndNormalizesInlineFormatting() {
        val md = """
            # Main Title
            ## Subtitle
            Plain paragraph with **bold**, *italic*, `code`, and [Docs](https://example.org).

            - Bullet one
            - Bullet two

            1. First item
            2. Second item

            > A wise quote.

            ---

            ```kotlin
            val x = 1
            ```
        """.trimIndent()

        val blocks = MarkdownParser.parse(md)
        assertTrue(blocks[0] is MdBlock.Heading)
        assertEquals(1, (blocks[0] as MdBlock.Heading).level)
        assertEquals(2, (blocks[1] as MdBlock.Heading).level)
        val para = blocks[2] as MdBlock.Paragraph
        assertEquals("Plain paragraph with bold, italic, code, and Docs (https://example.org).", para.text)
        assertTrue(blocks.any { it is MdBlock.BulletItem })
        assertTrue(blocks.any { it is MdBlock.NumberedItem })
        assertTrue(blocks.any { it is MdBlock.Blockquote })
        assertTrue(blocks.any { it is MdBlock.HorizontalRule })
        assertTrue(blocks.any { it is MdBlock.CodeBlock })
    }

    @Test
    fun paginatesLongContentAndEmptyInputAndWrapsLongTokens() {
        val emptyPages = MarkdownPdfPaginator.paginate(emptyList(), MarkdownPageSize.A4, MarkdownFontScale.STANDARD)
        assertEquals(1, emptyPages.size)

        val longWord = "A".repeat(120)
        val wrapped = MarkdownPdfPaginator.wrapText(longWord, maxWidthPt = 200f, fontSizePt = 10f, isMono = true)
        assertTrue(wrapped.size >= 3)
        assertEquals(120, wrapped.sumOf { it.length })

        val manyBlocks = List(120) { i -> MdBlock.Paragraph("Paragraph number $i with enough words to overflow onto multiple printable PDF pages cleanly.") }
        val pages = MarkdownPdfPaginator.paginate(manyBlocks, MarkdownPageSize.LETTER, MarkdownFontScale.LARGE)
        assertTrue(pages.size >= 3)
        assertEquals(1, pages.first().pageNumber)
        assertEquals(pages.size, pages.last().pageNumber)
    }
}
