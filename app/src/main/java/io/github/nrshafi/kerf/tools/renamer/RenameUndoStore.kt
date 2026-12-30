package io.github.nrshafi.kerf.tools.renamer

import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RenameUndoStore(
    private val filePath: Path,
    private val maxBatches: Int = 20,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): RenameUndoJournal {
        if (!SafeFileOps.existsNoFollow(filePath)) return RenameUndoJournal()
        return try {
            val raw = String(Files.readAllBytes(filePath), StandardCharsets.UTF_8)
            json.decodeFromString<RenameUndoJournal>(raw)
        } catch (_: Exception) {
            RenameUndoJournal()
        }
    }

    fun appendBatch(record: RenameBatchRecord): RenameUndoJournal {
        val updatedList = (listOf(record) + load().batches)
            .sortedByDescending { it.timestampMillis }
            .take(maxBatches)
        val journal = RenameUndoJournal(version = 1, batches = updatedList)
        SafeFileOps.writeTextAtomically(filePath, json.encodeToString(journal))
        return journal
    }

    fun markReverted(batchId: String): RenameUndoJournal {
        val updatedList = load().batches.map { batch ->
            if (batch.batchId == batchId) batch.copy(reverted = true) else batch
        }
        val journal = RenameUndoJournal(version = 1, batches = updatedList)
        SafeFileOps.writeTextAtomically(filePath, json.encodeToString(journal))
        return journal
    }
}
