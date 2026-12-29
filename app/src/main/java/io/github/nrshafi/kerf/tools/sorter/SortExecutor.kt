package io.github.nrshafi.kerf.tools.sorter

import io.github.nrshafi.kerf.core.storage.MediaScanHelper
import io.github.nrshafi.kerf.core.storage.SafeFileOps
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.UUID

class SortExecutor(
    private val undoJournalStore: UndoJournalStore,
    private val mediaScanHelper: MediaScanHelper,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
    fun execute(plan: SortPlan): SortExecutionOutcome {
        val selected = plan.selectedItems
        if (selected.isEmpty()) {
            return SortExecutionOutcome(batchId = null, movedCount = 0, failedCount = 0, totalBytes = 0L)
        }

        val batchId = UUID.randomUUID().toString()
        val timestamp = clockMillis()
        val completedMoves = mutableListOf<CompletedMove>()
        val scanPaths = mutableListOf<String>()
        var failedCount = 0
        var totalBytes = 0L

        var lastPersistedCount = 0
        try {
            for (item in selected) {
                val src = Paths.get(item.originalPath)
                val dst = Paths.get(item.destinationPath)
                try {
                    if (!SafeFileOps.existsNoFollow(src) || Files.isSymbolicLink(src)) {
                        failedCount++
                        continue
                    }
                    val movedBytes = SafeFileOps.moveWithFallback(src, dst)
                    val record = CompletedMove(
                        originalPath = src.toAbsolutePath().normalize().toString(),
                        newPath = dst.toAbsolutePath().normalize().toString(),
                        sizeBytes = movedBytes,
                    )
                    completedMoves.add(record)
                    totalBytes += movedBytes
                    scanPaths.add(record.originalPath)
                    scanPaths.add(record.newPath)

                    // Persist on first move and every 10 moves to balance durability and flash I/O.
                    if (completedMoves.size == 1 || completedMoves.size - lastPersistedCount >= JOURNAL_FLUSH_INTERVAL) {
                        undoJournalStore.appendOrUpdateBatch(
                            SortBatchRecord(
                                batchId = batchId,
                                timestampMillis = timestamp,
                                moves = completedMoves.toList(),
                                reverted = false,
                            ),
                        )
                        lastPersistedCount = completedMoves.size
                    }
                } catch (_: IOException) {
                    failedCount++
                } catch (_: SecurityException) {
                    failedCount++
                }
            }
        } finally {
            if (completedMoves.isNotEmpty() && completedMoves.size != lastPersistedCount) {
                undoJournalStore.appendOrUpdateBatch(
                    SortBatchRecord(
                        batchId = batchId,
                        timestampMillis = timestamp,
                        moves = completedMoves.toList(),
                        reverted = false,
                    ),
                )
            }
        }

        if (scanPaths.isNotEmpty()) {
            mediaScanHelper.scanPaths(scanPaths)
        }

        return SortExecutionOutcome(
            batchId = if (completedMoves.isNotEmpty()) batchId else null,
            movedCount = completedMoves.size,
            failedCount = failedCount,
            totalBytes = totalBytes,
        )
    }

    fun undoBatch(batchId: String): UndoOutcome {
        val batch = undoJournalStore.load().batches.firstOrNull { it.batchId == batchId && !it.reverted }
            ?: return UndoOutcome(0, 0, 0, 0, 0)

        var restored = 0
        var renamed = 0
        var skippedMissing = 0
        var failed = 0
        val candidateEmptyDirs = linkedSetOf<Path>()
        val scanPaths = mutableListOf<String>()

        for (move in batch.moves.asReversed()) {
            val currentPath = Paths.get(move.newPath)
            val originalPath = Paths.get(move.originalPath)

            if (!SafeFileOps.existsNoFollow(currentPath) || Files.isSymbolicLink(currentPath)) {
                skippedMissing++
                continue
            }

            try {
                val originalParent = originalPath.parent
                if (originalParent != null) {
                    Files.createDirectories(originalParent)
                }
                val destination = if (!SafeFileOps.existsNoFollow(originalPath)) {
                    originalPath
                } else {
                    renamed++
                    SafeFileOps.resolveUniquePath(
                        targetDir = originalParent ?: currentPath.parent,
                        fileName = originalPath.fileName.toString(),
                        suffixTemplate = { idx ->
                            if (idx == 1) " (restored)" else " (restored $idx)"
                        },
                    )
                }
                SafeFileOps.moveWithFallback(currentPath, destination)
                restored++
                scanPaths.add(currentPath.toString())
                scanPaths.add(destination.toString())

                currentPath.parent?.let { parent ->
                    candidateEmptyDirs.add(parent)
                    parent.parent?.let { grandParent ->
                        if (originalParent != null && grandParent != originalParent) {
                            candidateEmptyDirs.add(grandParent)
                        }
                    }
                }
            } catch (_: IOException) {
                failed++
            } catch (_: SecurityException) {
                failed++
            }
        }

        // Remove auto-created destination subfolders only if empty (deepest paths first).
        var removedEmptyDirs = 0
        for (dir in candidateEmptyDirs.sortedByDescending { it.nameCount }) {
            try {
                if (Files.isDirectory(dir) && Files.list(dir).use { !it.findAny().isPresent }) {
                    Files.deleteIfExists(dir)
                    removedEmptyDirs++
                }
            } catch (_: IOException) {
                // Keep directory if non-empty or inaccessible.
            }
        }

        if (scanPaths.isNotEmpty()) {
            mediaScanHelper.scanPaths(scanPaths)
        }
        undoJournalStore.markReverted(batchId)

        return UndoOutcome(
            restoredCount = restored,
            renamedCount = renamed,
            skippedMissingCount = skippedMissing,
            failedCount = failed,
            removedEmptyDirs = removedEmptyDirs,
        )
    }

    private companion object {
        const val JOURNAL_FLUSH_INTERVAL = 10
    }
}
