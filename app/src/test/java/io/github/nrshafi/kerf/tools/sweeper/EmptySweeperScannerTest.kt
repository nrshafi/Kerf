package io.github.nrshafi.kerf.tools.sweeper

import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EmptySweeperScannerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun findsTopMostEmptyNestedDirsAndZeroByteFilesWhilePreservingMarkers() = runTest {
        val root = tempFolder.newFolder("storage").toPath()
        // Nested empty tree: empty_root/a/b -> should report only empty_root with nestedEmptyDirCount = 2
        val emptyNested = root.resolve("empty_root/a/b")
        Files.createDirectories(emptyNested)

        // Dir containing only .nomedia is NOT empty and .nomedia is NOT flagged as zero-byte orphan
        val mediaHiddenDir = root.resolve("hidden_dir")
        Files.createDirectories(mediaHiddenDir)
        Files.createFile(mediaHiddenDir.resolve(".nomedia"))

        // Non-empty dir with one real file and one 0-byte orphan
        val docs = root.resolve("Documents")
        Files.createDirectories(docs)
        Files.write(docs.resolve("real.txt"), "hello".toByteArray())
        Files.createFile(docs.resolve("orphan.tmp"))

        // Excluded empty folder must be skipped
        val excluded = root.resolve("ExcludedEmpty")
        Files.createDirectories(excluded)

        // .KerfTrash must be skipped
        val trash = root.resolve(".KerfTrash/items")
        Files.createDirectories(trash)

        val scanner = EmptySweeperScanner(
            isPathExcluded = { it == excluded.toAbsolutePath().normalize() },
        )
        val summary = scanner.scan(root)

        val emptyFolders = summary.candidates.filter { it.kind == SweeperItemKind.EMPTY_FOLDER }
        assertEquals(1, emptyFolders.size)
        assertEquals("empty_root", emptyFolders.first().name)
        assertEquals(2, emptyFolders.first().nestedEmptyDirCount)

        val zeroFiles = summary.candidates.filter { it.kind == SweeperItemKind.ZERO_BYTE_FILE }
        assertEquals(1, zeroFiles.size)
        assertEquals("orphan.tmp", zeroFiles.first().name)

        assertFalse(summary.candidates.any { it.name == ".nomedia" })
        assertFalse(summary.candidates.any { it.name == "ExcludedEmpty" })
        assertFalse(summary.candidates.any { it.path.contains(".KerfTrash") })
        assertTrue(summary.skippedCount >= 2)
    }
}
