package io.github.nrshafi.kerf.tools.duplicates

import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.core.storage.TrashMoveResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.attribute.FileTime

class DuplicateScannerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun threeStagePipelineDistinguishesSizePartialHashAndMiddleByteFullSha256() = runTest {
        val root = tempFolder.newFolder("dups").toPath()

        // Group A: large files (32 KB) with identical contents -> true duplicate
        val largeContent = ByteArray(32 * 1024) { (it % 251).toByte() }
        val dup1 = root.resolve("dup1.bin").also { Files.write(it, largeContent) }
        val dup2 = root.resolve("dup2.bin").also { Files.write(it, largeContent) }
        Files.setLastModifiedTime(dup1, FileTime.fromMillis(1_000L))
        Files.setLastModifiedTime(dup2, FileTime.fromMillis(2_000L))

        // Same size, identical 8 KB head and 8 KB tail, 1 differing middle byte -> NOT a duplicate!
        val middleDiff = largeContent.copyOf().also { it[16 * 1024] = (it[16 * 1024].toInt() xor 0xFF).toByte() }
        Files.write(root.resolve("middle_diff.bin"), middleDiff)

        // Same size, differing head byte -> rejected in partial hash stage
        val headDiff = largeContent.copyOf().also { it[0] = (it[0].toInt() xor 0x0F).toByte() }
        Files.write(root.resolve("head_diff.bin"), headDiff)

        // Unique size -> rejected in size stage
        Files.write(root.resolve("unique_size.bin"), ByteArray(100) { 0x11 })

        // Small duplicate pair (<= 16 KB) -> cached full hash path
        val smallBytes = "small-exact-duplicate".toByteArray()
        val s1 = root.resolve("s1.txt").also { Files.write(it, smallBytes) }
        val s2 = root.resolve("s2.txt").also { Files.write(it, smallBytes) }
        Files.setLastModifiedTime(s1, FileTime.fromMillis(5_000L))
        Files.setLastModifiedTime(s2, FileTime.fromMillis(3_000L))

        val result = DuplicateScanner().scan(root)
        assertEquals(2, result.groups.size)

        val largeGroup = result.groups[0]
        assertEquals(32L * 1024L, largeGroup.sizeBytes)
        assertEquals(listOf("dup1.bin", "dup2.bin"), largeGroup.files.map { it.name })
        assertEquals(32L * 1024L, largeGroup.reclaimableBytes)

        val smallGroup = result.groups[1]
        assertEquals(smallBytes.size.toLong(), smallGroup.sizeBytes)
        assertEquals(listOf("s2.txt", "s1.txt"), smallGroup.files.map { it.name })
    }

    @Test
    fun skipsSymlinksTrashFolderExclusionsAndDeduplicatesHardlinks() = runTest {
        val root = tempFolder.newFolder("safety").toPath()
        val payload = ByteArray(1024) { 0x5A }

        val orig = root.resolve("orig.bin").also { Files.write(it, payload) }
        val trashDir = Files.createDirectories(root.resolve(TrashManager.TRASH_DIR_NAME).resolve("items").resolve("abc"))
        Files.write(trashDir.resolve("trashed_copy.bin"), payload)

        val excludedDir = Files.createDirectories(root.resolve("Excluded"))
        Files.write(excludedDir.resolve("excluded_copy.bin"), payload)

        val externalDir = tempFolder.newFolder("external").toPath()
        val extFile = externalDir.resolve("ext_copy.bin").also { Files.write(it, payload) }
        Files.createSymbolicLink(root.resolve("symlink_copy.bin"), extFile)

        val hardlink = root.resolve("hardlink.bin")
        try {
            Files.createLink(hardlink, orig)
        } catch (_: Exception) {
            // Skip hardlink assertion if host FS forbids it
        }

        val result = DuplicateScanner(
            isPathExcluded = { path -> path.toAbsolutePath().normalize().startsWith(excludedDir.toAbsolutePath().normalize()) },
        ).scan(root)

        assertTrue(result.groups.isEmpty())
    }

    @Test
    fun selectionGuardForbidsSelectingEveryCopyAndIntegratesWithTrash() = runTest {
        val root = tempFolder.newFolder("guard").toPath()
        val appFiles = tempFolder.newFolder("app_files").toPath()
        val trashRoot = root.resolve(TrashManager.TRASH_DIR_NAME)
        val trashManager = TrashManager(
            manifestPath = appFiles.resolve("trash_manifest.json"),
            trashRootForPath = { trashRoot },
        )

        val bytes = "duplicate-payload".toByteArray()
        val a = root.resolve("a.txt").also { Files.write(it, bytes) }
        val b = root.resolve("b.txt").also { Files.write(it, bytes) }
        val c = root.resolve("c.txt").also { Files.write(it, bytes) }
        Files.setLastModifiedTime(a, FileTime.fromMillis(1_000L))
        Files.setLastModifiedTime(b, FileTime.fromMillis(2_000L))
        Files.setLastModifiedTime(c, FileTime.fromMillis(3_000L))

        val groups = DuplicateScanner().scan(root).groups
        assertEquals(1, groups.size)
        val group = groups.first()

        var selected = emptySet<String>()
        val t1 = DuplicateSelectionGuard.toggleSelection(groups, selected, group.sha256, b.toString())
        assertFalse(t1.blockedLastCopy)
        selected = t1.selectedPaths

        val t2 = DuplicateSelectionGuard.toggleSelection(groups, selected, group.sha256, c.toString())
        assertFalse(t2.blockedLastCopy)
        selected = t2.selectedPaths

        // Attempting to select the final remaining copy `a` MUST be blocked
        assertTrue(DuplicateSelectionGuard.isLastProtectedCopy(group, a.toString(), selected))
        val blocked = DuplicateSelectionGuard.toggleSelection(groups, selected, group.sha256, a.toString())
        assertTrue(blocked.blockedLastCopy)
        assertEquals(selected, blocked.selectedPaths)

        // sanitizeForDeletion defends even if caller passes all 3 paths
        val sanitized = DuplicateSelectionGuard.sanitizeForDeletion(groups, group.files.map { it.path }.toSet())
        assertEquals(2, sanitized.size)

        // Keep oldest / keep newest helpers
        assertEquals(setOf(b.toString(), c.toString()), DuplicateSelectionGuard.selectKeepOldest(groups))
        assertEquals(setOf(a.toString(), b.toString()), DuplicateSelectionGuard.selectKeepNewest(groups))

        // Move selected duplicates to Trash and verify kept copy `a` remains intact
        for (path in DuplicateSelectionGuard.selectKeepOldest(groups)) {
            assertTrue(trashManager.moveToTrash(Paths.get(path)) is TrashMoveResult.Moved)
        }
        assertTrue(Files.exists(a))
        assertFalse(Files.exists(b))
        assertFalse(Files.exists(c))
        assertEquals(2, trashManager.listEntries().size)
    }
}
