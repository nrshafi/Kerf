package io.github.nrshafi.kerf.tools.folderdiff

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderDiffEngineTest {
    @Test
    fun detectsAddedRemovedModifiedAndIdenticalAcrossBothModes() {
        val root = Files.createTempDirectory("kerf_fdiff_test_")
        try {
            val left = Files.createDirectories(root.resolve("left"))
            val right = Files.createDirectories(root.resolve("right"))
            val baseTime = FileTime.fromMillis(1_700_000_000_000L)

            // Identical
            Files.write(left.resolve("same.txt"), "hello".toByteArray(StandardCharsets.UTF_8))
            Files.write(right.resolve("same.txt"), "hello".toByteArray(StandardCharsets.UTF_8))
            Files.setLastModifiedTime(left.resolve("same.txt"), baseTime)
            Files.setLastModifiedTime(right.resolve("same.txt"), baseTime)

            // Removed (only in left)
            Files.write(left.resolve("only_left.txt"), "bye".toByteArray(StandardCharsets.UTF_8))

            // Added (only in right)
            Files.createDirectories(right.resolve("sub"))
            Files.write(right.resolve("sub/only_right.txt"), "new".toByteArray(StandardCharsets.UTF_8))

            // Size modified
            Files.write(left.resolve("size.txt"), "123".toByteArray(StandardCharsets.UTF_8))
            Files.write(right.resolve("size.txt"), "12345".toByteArray(StandardCharsets.UTF_8))

            // Same size & mtime, different content (detected only in DEEP_SHA256)
            Files.write(left.resolve("secret.txt"), "AAAA".toByteArray(StandardCharsets.UTF_8))
            Files.write(right.resolve("secret.txt"), "AAAB".toByteArray(StandardCharsets.UTF_8))
            Files.setLastModifiedTime(left.resolve("secret.txt"), baseTime)
            Files.setLastModifiedTime(right.resolve("secret.txt"), baseTime)

            val engine = FolderDiffEngine()
            val fast = engine.compare(left, right, FolderDiffMode.FAST_META)
            assertEquals(1, fast.addedCount)
            assertEquals(1, fast.removedCount)
            assertEquals(1, fast.modifiedCount)
            assertEquals(2, fast.identicalCount)

            val deep = engine.compare(left, right, FolderDiffMode.DEEP_SHA256)
            assertEquals(1, deep.addedCount)
            assertEquals(1, deep.removedCount)
            assertEquals(2, deep.modifiedCount)
            assertEquals(1, deep.identicalCount)
            assertEquals(
                DiffEntryStatus.MODIFIED,
                deep.entries.first { it.relativePath == "secret.txt" }.status,
            )

            val report = FolderDiffEngine.formatReport("L", "R", deep)
            assertTrue(report.contains("+ sub/only_right.txt"))
            assertTrue(report.contains("- only_left.txt"))
            assertTrue(report.contains("~ secret.txt"))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsIdenticalFolders() {
        val dir = Files.createTempDirectory("kerf_fdiff_same_")
        try {
            FolderDiffEngine().compare(dir, dir, FolderDiffMode.FAST_META)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
