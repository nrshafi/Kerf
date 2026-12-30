package io.github.nrshafi.kerf.tools.formatter

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

object StructuredFormatterEngine {
    private val prettyJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }
    private val compactJson = Json {
        prettyPrint = false
    }

    fun detectFormat(raw: String, requested: DataFormatKind): DataFormatKind {
        if (requested != DataFormatKind.AUTO) return requested
        val trimmed = raw.trimStart()
        return when {
            trimmed.startsWith('{') || trimmed.startsWith('[') -> DataFormatKind.JSON
            trimmed.startsWith('<') -> DataFormatKind.XML
            else -> DataFormatKind.CSV
        }
    }

    fun formatPretty(raw: String, requested: DataFormatKind): FormatterResult {
        if (raw.isBlank()) {
            return FormatterResult(DataFormatKind.AUTO, "", true, statsSummary = "Empty input")
        }
        return when (val kind = detectFormat(raw, requested)) {
            DataFormatKind.JSON -> formatJson(raw, pretty = true)
            DataFormatKind.XML -> formatXml(raw, pretty = true)
            DataFormatKind.CSV, DataFormatKind.AUTO -> formatCsv(raw, minify = false)
        }
    }

    fun minify(raw: String, requested: DataFormatKind): FormatterResult {
        if (raw.isBlank()) {
            return FormatterResult(DataFormatKind.AUTO, "", true, statsSummary = "Empty input")
        }
        return when (detectFormat(raw, requested)) {
            DataFormatKind.JSON -> formatJson(raw, pretty = false)
            DataFormatKind.XML -> formatXml(raw, pretty = false)
            DataFormatKind.CSV, DataFormatKind.AUTO -> formatCsv(raw, minify = true)
        }
    }

    fun convertCsvToJson(raw: String): FormatterResult {
        val rows = parseCsvRows(raw)
        if (rows.isEmpty()) {
            return FormatterResult(DataFormatKind.CSV, "[]", true, statsSummary = "0 rows")
        }
        val headers = rows.first().mapIndexed { idx, col -> col.trim().ifEmpty { "column_${idx + 1}" } }
        val dataRows = rows.drop(1)
        val array = buildJsonArray {
            for (row in dataRows) {
                add(
                    buildJsonObject {
                        for (i in headers.indices) {
                            put(headers[i], JsonPrimitive(row.getOrElse(i) { "" }))
                        }
                    },
                )
            }
        }
        return FormatterResult(
            detectedFormat = DataFormatKind.JSON,
            formatted = prettyJson.encodeToString(JsonElement.serializer(), array),
            isValid = true,
            statsSummary = "Converted ${dataRows.size} row(s), ${headers.size} column(s) to JSON",
        )
    }

    private fun formatJson(raw: String, pretty: Boolean): FormatterResult {
        return try {
            val element = compactJson.parseToJsonElement(raw)
            val stats = jsonStats(element)
            val output = if (pretty) {
                prettyJson.encodeToString(JsonElement.serializer(), element)
            } else {
                compactJson.encodeToString(JsonElement.serializer(), element)
            }
            FormatterResult(
                detectedFormat = DataFormatKind.JSON,
                formatted = output,
                isValid = true,
                statsSummary = "Valid JSON · keys: ${stats.first} · arrays: ${stats.second} · max depth: ${stats.third}",
            )
        } catch (ex: Exception) {
            FormatterResult(
                detectedFormat = DataFormatKind.JSON,
                formatted = "",
                isValid = false,
                errorMessage = ex.message ?: "Invalid JSON",
            )
        }
    }

    private fun jsonStats(el: JsonElement, depth: Int = 1): Triple<Int, Int, Int> {
        return when (el) {
            is JsonObject -> {
                var keys = el.size
                var arrays = 0
                var maxDepth = depth
                for (child in el.values) {
                    val (ck, ca, cd) = jsonStats(child, depth + 1)
                    keys += ck
                    arrays += ca
                    if (cd > maxDepth) maxDepth = cd
                }
                Triple(keys, arrays, maxDepth)
            }
            is JsonArray -> {
                var keys = 0
                var arrays = 1
                var maxDepth = depth
                for (child in el) {
                    val (ck, ca, cd) = jsonStats(child, depth + 1)
                    keys += ck
                    arrays += ca
                    if (cd > maxDepth) maxDepth = cd
                }
                Triple(keys, arrays, maxDepth)
            }
            else -> Triple(0, 0, depth)
        }
    }

    private fun formatXml(raw: String, pretty: Boolean): FormatterResult {
        val out = StringBuilder(raw.length + 64)
        val tagStack = ArrayDeque<String>()
        var i = 0
        val n = raw.length
        var line = 1
        var col = 1
        var elementCount = 0

        fun advance(ch: Char) {
            if (ch == '\n') {
                line++
                col = 1
            } else {
                col++
            }
        }

        fun appendIndent(level: Int) {
            if (!pretty) return
            if (out.isNotEmpty() && out.last() != '\n') out.append('\n')
            repeat(level) { out.append("  ") }
        }

        while (i < n) {
            if (raw[i] == '<') {
                val startLine = line
                val startCol = col
                when {
                    raw.startsWith("<!--", i) -> {
                        val end = raw.indexOf("-->", i + 4)
                        if (end == -1) {
                            return xmlError("Unclosed comment at line $startLine:$startCol")
                        }
                        val token = raw.substring(i, end + 3)
                        appendIndent(tagStack.size)
                        out.append(token)
                        token.forEach(::advance)
                        i = end + 3
                    }
                    raw.startsWith("<![CDATA[", i) -> {
                        val end = raw.indexOf("]]>", i + 9)
                        if (end == -1) {
                            return xmlError("Unclosed CDATA at line $startLine:$startCol")
                        }
                        val token = raw.substring(i, end + 3)
                        out.append(token)
                        token.forEach(::advance)
                        i = end + 3
                    }
                    raw.startsWith("<?", i) -> {
                        val end = raw.indexOf("?>", i + 2)
                        if (end == -1) {
                            return xmlError("Unclosed processing instruction at line $startLine:$startCol")
                        }
                        val token = raw.substring(i, end + 2)
                        appendIndent(tagStack.size)
                        out.append(token)
                        token.forEach(::advance)
                        i = end + 2
                    }
                    raw.startsWith("<!", i) -> {
                        val end = findTagClose(raw, i + 2)
                        if (end == -1) {
                            return xmlError("Unclosed declaration at line $startLine:$startCol")
                        }
                        val token = raw.substring(i, end + 1)
                        appendIndent(tagStack.size)
                        out.append(token)
                        token.forEach(::advance)
                        i = end + 1
                    }
                    i + 1 < n && raw[i + 1] == '/' -> {
                        val end = findTagClose(raw, i + 2)
                        if (end == -1) {
                            return xmlError("Unclosed closing tag at line $startLine:$startCol")
                        }
                        val token = raw.substring(i, end + 1)
                        val name = raw.substring(i + 2, end).trim()
                        val open = tagStack.removeLastOrNull()
                            ?: return xmlError("Unexpected closing tag </$name> at line $startLine:$startCol")
                        if (open != name) {
                            return xmlError("Mismatched tag: expected </$open>, got </$name> at line $startLine:$startCol")
                        }
                        if (pretty && out.isNotEmpty() && out.last() == '\n') {
                            repeat(tagStack.size) { out.append("  ") }
                        } else if (pretty && endsWithTagClose(out)) {
                            appendIndent(tagStack.size)
                        }
                        out.append("</").append(name).append('>')
                        token.forEach(::advance)
                        i = end + 1
                    }
                    else -> {
                        val end = findTagClose(raw, i + 1)
                        if (end == -1) {
                            return xmlError("Unclosed tag at line $startLine:$startCol")
                        }
                        val token = raw.substring(i, end + 1)
                        val inner = raw.substring(i + 1, end).trim()
                        val selfClosing = inner.endsWith('/')
                        val cleanInner = if (selfClosing) inner.dropLast(1).trim() else inner
                        val tagName = cleanInner.takeWhile { !it.isWhitespace() }
                        if (tagName.isEmpty()) {
                            return xmlError("Empty tag name at line $startLine:$startCol")
                        }
                        appendIndent(tagStack.size)
                        out.append('<').append(cleanInner)
                        if (selfClosing) {
                            out.append("/>")
                        } else {
                            out.append('>')
                            tagStack.addLast(tagName)
                        }
                        elementCount++
                        token.forEach(::advance)
                        i = end + 1
                    }
                }
            } else {
                val nextTag = raw.indexOf('<', i).let { if (it == -1) n else it }
                val text = raw.substring(i, nextTag)
                text.forEach(::advance)
                val trimmed = text.trim()
                if (trimmed.isNotEmpty()) {
                    out.append(trimmed)
                }
                i = nextTag
            }
        }

        if (tagStack.isNotEmpty()) {
            return xmlError("Unclosed tag <${tagStack.last()}> at end of document")
        }
        return FormatterResult(
            detectedFormat = DataFormatKind.XML,
            formatted = out.toString(),
            isValid = true,
            statsSummary = "Well-formed XML · $elementCount element(s)",
        )
    }

    private fun xmlError(msg: String): FormatterResult = FormatterResult(
        detectedFormat = DataFormatKind.XML,
        formatted = "",
        isValid = false,
        errorMessage = msg,
    )

    private fun findTagClose(raw: String, start: Int): Int {
        var inQuote: Char? = null
        for (idx in start until raw.length) {
            val ch = raw[idx]
            if (inQuote != null) {
                if (ch == inQuote) inQuote = null
            } else if (ch == '"' || ch == '\'') {
                inQuote = ch
            } else if (ch == '>') {
                return idx
            }
        }
        return -1
    }

    private fun endsWithTagClose(sb: StringBuilder): Boolean = sb.isNotEmpty() && sb.last() == '>'

    private fun formatCsv(raw: String, minify: Boolean): FormatterResult {
        val rows = parseCsvRows(raw)
        if (rows.isEmpty()) {
            return FormatterResult(DataFormatKind.CSV, "", true, statsSummary = "0 rows")
        }
        val expectedCols = rows.first().size
        val raggedRows = rows.count { it.size != expectedCols }
        val output = if (minify) {
            rows.joinToString("\n") { row ->
                row.joinToString(",") { cell -> escapeCsvCell(cell, forceQuotes = false) }
            }
        } else {
            val widths = IntArray(rows.maxOf { it.size })
            rows.forEach { row ->
                row.forEachIndexed { idx, cell ->
                    val len = escapeCsvCell(cell, forceQuotes = false).length
                    if (len > widths[idx]) widths[idx] = len
                }
            }
            rows.joinToString("\n") { row ->
                row.mapIndexed { idx, cell ->
                    escapeCsvCell(cell, forceQuotes = false).padEnd(widths[idx])
                }.joinToString(", ")
            }
        }
        val note = if (raggedRows > 0) " · $raggedRows ragged row(s)" else ""
        return FormatterResult(
            detectedFormat = DataFormatKind.CSV,
            formatted = output,
            isValid = raggedRows == 0,
            errorMessage = if (raggedRows > 0) "$raggedRows row(s) have inconsistent column counts" else null,
            statsSummary = "${rows.size} row(s) · $expectedCols column(s)$note",
        )
    }

    fun parseCsvRows(raw: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < raw.length && raw[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                    }
                    '\r' -> {
                        if (i + 1 < raw.length && raw[i + 1] == '\n') i++
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                        if (currentRow.any { it.isNotEmpty() } || currentRow.size > 1) rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    '\n' -> {
                        currentRow.add(cell.toString())
                        cell.setLength(0)
                        if (currentRow.any { it.isNotEmpty() } || currentRow.size > 1) rows.add(currentRow)
                        currentRow = mutableListOf()
                    }
                    else -> cell.append(ch)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            if (currentRow.any { it.isNotEmpty() } || currentRow.size > 1) rows.add(currentRow)
        }
        return rows
    }

    private fun escapeCsvCell(value: String, forceQuotes: Boolean): String {
        val needsQuotes = forceQuotes || value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
