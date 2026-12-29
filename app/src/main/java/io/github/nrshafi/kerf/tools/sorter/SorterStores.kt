package io.github.nrshafi.kerf.tools.sorter

import io.github.nrshafi.kerf.core.storage.SafeFileOps
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

class SorterRulesStore(
    private val filePath: Path,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun load(): SorterConfig {
        if (!SafeFileOps.existsNoFollow(filePath)) return SorterConfig()
        return try {
            val raw = String(Files.readAllBytes(filePath), java.nio.charset.StandardCharsets.UTF_8)
            json.decodeFromString<SorterConfig>(raw)
        } catch (_: Exception) {
            SorterConfig()
        }
    }

    fun save(config: SorterConfig) {
        val encoded = json.encodeToString(config)
        SafeFileOps.writeTextAtomically(filePath, encoded)
    }
}

class UndoJournalStore(
    private val filePath: Path,
    private val maxBatches: Int = 25,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): UndoJournal {
        if (!SafeFileOps.existsNoFollow(filePath)) return UndoJournal()
        return try {
            val raw = String(Files.readAllBytes(filePath), java.nio.charset.StandardCharsets.UTF_8)
            json.decodeFromString<UndoJournal>(raw)
        } catch (_: Exception) {
            UndoJournal()
        }
    }

    fun appendOrUpdateBatch(record: SortBatchRecord): UndoJournal {
        val existing = load().batches.toMutableList()
        val idx = existing.indexOfFirst { it.batchId == record.batchId }
        if (idx >= 0) {
            existing[idx] = record
        } else {
            existing.add(0, record)
        }
        val capped = existing.sortedByDescending { it.timestampMillis }.take(maxBatches)
        val updated = UndoJournal(version = 1, batches = capped)
        save(updated)
        return updated
    }

    fun markReverted(batchId: String): UndoJournal {
        val existing = load().batches.map { batch ->
            if (batch.batchId == batchId) batch.copy(reverted = true) else batch
        }
        val updated = UndoJournal(version = 1, batches = existing)
        save(updated)
        return updated
    }

    private fun save(journal: UndoJournal) {
        try {
            val encoded = json.encodeToString(journal)
            SafeFileOps.writeTextAtomically(filePath, encoded)
        } catch (ex: IOException) {
            throw ex
        }
    }
}
