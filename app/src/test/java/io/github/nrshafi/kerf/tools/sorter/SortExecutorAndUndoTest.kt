package io.github.nrshafi.kerf.tools.sorter

import io.github.nrshafi.kerf.core.storage.NoOpMediaScanHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.time.ZoneOffset

class SortExecutorAndUndoTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun executeAndUndoHandlesNormalRestoreMissingFileOccupiedPathAndEmptyDirCleanup() {
        val downloads = tempFolder.newFolder("Download").toPath()
        val journalPath = tempFolder.newFolder("app").toPath().resolve("sorter_undo_journal.json")

        val docA = downloads.resolve("a.pdf")
        val docB = downloads.resolve("b.pdf")
        val docC = downloads.resolve("c.pdf")
        Files.writeString(docA, "alpha")
        Files.writeString(docB, "beta")
        Files.writeString(docC, "gamma")

        val planner = SortPlanner(zoneId = ZoneOffset.UTC)
        val plan = planner.plan(
            sourceRoots = mapOf(SortSourceId.DOWNLOADS to downloads),
            config = SorterConfig(),
        )
        assertEquals(3, plan.items.size)

        val journalStore = UndoJournalStore(journalPath)
        val executor = SortExecutor(journalStore, NoOpMediaScanHelper, clockMillis = { 10_000L })
        val execution = executor.execute(plan)

        assertEquals(3, execution.movedCount)
        assertEquals(0, execution.failedCount)
        val batchId = requireNotNull(execution.batchId)
        assertTrue(Files.exists(downloads.resolve("Documents/a.pdf")))
        assertTrue(Files.exists(downloads.resolve("Documents/b.pdf")))
        assertTrue(Files.exists(downloads.resolve("Documents/c.pdf")))

        // Simulate missing file (b.pdf deleted externally) and occupied original path (c.pdf)
        Files.delete(downloads.resolve("Documents/b.pdf"))
        Files.writeString(docC, "new-unrelated-c")

        val undo = executor.undoBatch(batchId)
        assertEquals(2, undo.restoredCount)
        assertEquals(1, undo.renamedCount)
        assertEquals(1, undo.skippedMissingCount)
        assertEquals(0, undo.failedCount)
        assertEquals(1, undo.removedEmptyDirs)

        assertEquals("alpha", Files.readString(docA))
        assertEquals("new-unrelated-c", Files.readString(docC))
        assertEquals("gamma", Files.readString(downloads.resolve("c (restored).pdf")))
        assertFalse(Files.exists(downloads.resolve("Documents")))
        assertTrue(journalStore.load().batches.first().reverted)
    }

    @Test
    fun undoJournalCapsHistoryAt25Batches() {
        val journalPath = tempFolder.newFolder("cap").toPath().resolve("journal.json")
        val store = UndoJournalStore(journalPath, maxBatches = 25)

        for (i in 1..30) {
            store.appendOrUpdateBatch(
                SortBatchRecord(
                    batchId = "batch-$i",
                    timestampMillis = i.toLong(),
                    moves = listOf(CompletedMove("/a/$i", "/b/$i", 10L)),
                ),
            )
        }
        val batches = store.load().batches
        assertEquals(25, batches.size)
        assertEquals("batch-30", batches.first().batchId)
        assertEquals("batch-6", batches.last().batchId)
    }

    @Test
    fun moveWithFallbackGuardsOverwriteUnlessAllowed() {
        val dir = tempFolder.newFolder("move").toPath()
        val src = dir.resolve("src.txt")
        val dst = dir.resolve("dst.txt")
        Files.writeString(src, "new-content")
        Files.writeString(dst, "old-content")

        var threw = false
        try {
            io.github.nrshafi.kerf.core.storage.SafeFileOps.moveWithFallback(src, dst, allowOverwrite = false)
        } catch (_: java.io.IOException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals("old-content", Files.readString(dst))
        assertTrue(Files.exists(src))

        val movedBytes = io.github.nrshafi.kerf.core.storage.SafeFileOps.moveWithFallback(
            src,
            dst,
            allowOverwrite = true,
        )
        assertEquals("new-content".length.toLong(), movedBytes)
        assertEquals("new-content", Files.readString(dst))
        assertFalse(Files.exists(src))
    }
}
