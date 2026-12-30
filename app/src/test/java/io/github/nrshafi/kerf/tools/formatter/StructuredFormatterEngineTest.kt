package io.github.nrshafi.kerf.tools.formatter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredFormatterEngineTest {
    @Test
    fun formatsAndMinifiesJsonAndRejectsInvalidJson() {
        val raw = "{\"b\":1,\"a\":[true,false]}"
        val pretty = StructuredFormatterEngine.formatPretty(raw, DataFormatKind.AUTO)
        assertTrue(pretty.isValid)
        assertEquals(DataFormatKind.JSON, pretty.detectedFormat)
        assertTrue(pretty.formatted.contains("\n  \"b\": 1"))

        val minified = StructuredFormatterEngine.minify(pretty.formatted, DataFormatKind.JSON)
        assertEquals(raw, minified.formatted)

        val bad = StructuredFormatterEngine.formatPretty("{broken", DataFormatKind.JSON)
        assertFalse(bad.isValid)
    }

    @Test
    fun formatsValidatesXmlIncludingCommentsAndCdata() {
        val xml = "<?xml version=\"1.0\"?><!-- note --><root><item id=\"1\">hi</item><empty/><raw><![CDATA[<a>&b]]></raw></root>"
        val pretty = StructuredFormatterEngine.formatPretty(xml, DataFormatKind.AUTO)
        assertTrue(pretty.isValid)
        assertEquals(DataFormatKind.XML, pretty.detectedFormat)
        assertTrue(pretty.formatted.contains("<item id=\"1\">hi</item>"))

        val mismatch = StructuredFormatterEngine.formatPretty("<root><a></root>", DataFormatKind.XML)
        assertFalse(mismatch.isValid)
        assertTrue(mismatch.errorMessage.orEmpty().contains("Mismatched tag"))

        val unclosed = StructuredFormatterEngine.formatPretty("<root><a>ok</a>", DataFormatKind.XML)
        assertFalse(unclosed.isValid)
        assertTrue(unclosed.errorMessage.orEmpty().contains("Unclosed tag"))
    }

    @Test
    fun parsesRfc4180CsvAndConvertsToJson() {
        val csv = "name,note\n\"Alice, A.\",\"He said \"\"hi\"\"\"\nBob,ok"
        val rows = StructuredFormatterEngine.parseCsvRows(csv)
        assertEquals(3, rows.size)
        assertEquals("Alice, A.", rows[1][0])
        assertEquals("He said \"hi\"", rows[1][1])

        val json = StructuredFormatterEngine.convertCsvToJson(csv)
        assertTrue(json.isValid)
        assertTrue(json.formatted.contains("\"name\": \"Alice, A.\""))
        assertTrue(json.formatted.contains("\"note\": \"He said \\\"hi\\\"\""))
    }
}
