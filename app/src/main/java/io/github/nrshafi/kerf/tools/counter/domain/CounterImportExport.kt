package io.github.nrshafi.kerf.tools.counter.domain

import kotlinx.serialization.json.Json
import java.util.UUID

enum class CounterImportMode {
    MERGE,
    REPLACE,
}

data class CounterImportResult(
    val counters: List<CounterItem>,
    val skippedRows: Int = 0,
)

object CounterImportExport {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun exportJson(payload: CounterStorePayload): String =
        json.encodeToString(CounterStorePayload.serializer(), payload)

    fun importJson(rawText: String, nowMillis: Long): Result<CounterStorePayload> {
        val cleaned = rawText.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("JSON file is empty"))
        }
        return runCatching {
            val decoded = json.decodeFromString<CounterStorePayload>(cleaned)
            val normalized = decoded.counters.mapIndexed { index, item ->
                CounterEngine.normalizeItem(
                    item.copy(
                        id = item.id.ifBlank { UUID.randomUUID().toString() },
                        sortOrder = index,
                    ),
                    nowMillis = nowMillis,
                )
            }
            decoded.copy(schemaVersion = 1, counters = normalized)
        }
    }

    /**
     * Exports standard RFC 4180 CSV with columns: name,value,step,goal,tag
     */
    fun exportCsv(counters: List<CounterItem>): String {
        val sb = StringBuilder()
        sb.append("name,value,step,goal,tag\n")
        counters.forEach { item ->
            sb.append(escapeCsv(item.name)).append(',')
            sb.append(item.value).append(',')
            sb.append(item.step).append(',')
            sb.append(item.goalValue?.toString().orEmpty()).append(',')
            sb.append(escapeCsv(item.tag)).append('\n')
        }
        return sb.toString()
    }

    /**
     * Permissive RFC 4180 CSV parser compatible with both Kerf (name,value,step,goal,tag)
     * and gentlecat/counter (name,value) exports.
     */
    fun importCsv(rawText: String, nowMillis: Long): Result<CounterImportResult> {
        val cleaned = rawText.removePrefix("\uFEFF")
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("CSV file is empty"))
        }
        val rows = parseRfc4180Rows(cleaned)
        if (rows.isEmpty()) {
            return Result.failure(IllegalArgumentException("No CSV rows found"))
        }

        val first = rows.first()
        val hasHeader = first.size >= 2 &&
            first[0].trim().equals("name", ignoreCase = true) &&
            first[1].trim().equals("value", ignoreCase = true)
        val dataRows = if (hasHeader) rows.drop(1) else rows

        val imported = mutableListOf<CounterItem>()
        var skipped = 0
        dataRows.forEachIndexed { index, cols ->
            if (cols.isEmpty() || cols.all { it.isBlank() }) return@forEachIndexed
            if (cols.size < 2) {
                skipped++
                return@forEachIndexed
            }
            val name = cols[0].trim()
            val value = cols[1].trim().toLongOrNull()
            if (name.isEmpty() || value == null) {
                skipped++
                return@forEachIndexed
            }
            val step = cols.getOrNull(2)?.trim()?.toLongOrNull()?.takeIf { it > 0L } ?: 1L
            val goal = cols.getOrNull(3)?.trim()?.takeIf { it.isNotEmpty() }?.toLongOrNull()?.takeIf { it > 0L }
            val tag = cols.getOrNull(4)?.trim().orEmpty()
            val rawItem = CounterItem(
                id = UUID.randomUUID().toString(),
                name = name,
                value = value,
                defaultValue = 0L,
                step = step,
                goalValue = goal,
                tag = tag,
                colorTokenIndex = index % CounterEngine.COLOR_TOKEN_COUNT,
                lastResetEpochMillis = nowMillis,
                createdEpochMillis = nowMillis,
                sortOrder = index,
            )
            imported.add(CounterEngine.normalizeItem(rawItem, nowMillis))
        }

        if (imported.isEmpty()) {
            return Result.failure(IllegalArgumentException("No valid counter rows found in CSV"))
        }
        return Result.success(CounterImportResult(counters = imported, skippedRows = skipped))
    }

    fun applyImport(
        existing: List<CounterItem>,
        incoming: List<CounterItem>,
        mode: CounterImportMode,
        nowMillis: Long,
    ): List<CounterItem> {
        val rawResult = when (mode) {
            CounterImportMode.REPLACE -> incoming
            CounterImportMode.MERGE -> {
                val existingIds = existing.map { it.id }.toMutableSet()
                val appended = incoming.map { item ->
                    val uniqueId = if (item.id in existingIds) {
                        UUID.randomUUID().toString()
                    } else {
                        item.id
                    }
                    existingIds.add(uniqueId)
                    item.copy(id = uniqueId)
                }
                existing + appended
            }
        }
        return rawResult.mapIndexed { index, item ->
            CounterEngine.normalizeItem(item.copy(sortOrder = index), nowMillis)
        }
    }

    private fun escapeCsv(field: String): String {
        val needsQuoting = field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuoting) {
            "\"${field.replace("\"", "\"\"")}\""
        } else {
            field
        }
    }

    private fun parseRfc4180Rows(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < input.length && input[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow.toList())
                        currentRow.clear()
                        if (i + 1 < input.length && input[i + 1] == '\n') {
                            i++
                        }
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> field.append(ch)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }
}
