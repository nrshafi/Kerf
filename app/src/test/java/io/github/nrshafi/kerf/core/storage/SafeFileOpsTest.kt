package io.github.nrshafi.kerf.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class SafeFileOpsTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolveUniquePathAvoidsDiskAndBatchCollisions() {
        val dir = tempFolder.newFolder("sort").toPath()
        Files.writeString(dir.resolve("report.pdf"), "existing")

        val reserved = mutableSetOf<String>()
        val first = SafeFileOps.resolveUniquePath(dir, "report.pdf", reserved)
        val second = SafeFileOps.resolveUniquePath(dir, "report.pdf", reserved)

        assertEquals("report (1).pdf", first.fileName.toString())
        assertEquals("report (2).pdf", second.fileName.toString())
    }

    @Test
    fun writeTextAtomicallyWritesAndLeavesNoTempFile() {
        val dir = tempFolder.newFolder("atomic").toPath()
        val target = dir.resolve("journal.json")

        SafeFileOps.writeTextAtomically(target, "{\"ok\":true}")
        assertEquals("{\"ok\":true}", Files.readString(target))
        assertFalse(Files.exists(dir.resolve(".journal.json.tmp")))
    }

    @Test
    fun deleteRecursivelyNoFollowSkipsSymlinkTargets() {
        val root = tempFolder.newFolder("root").toPath()
        val outside = tempFolder.newFolder("outside").toPath()
        val outsideSecret = outside.resolve("secret.txt")
        Files.writeString(outsideSecret, "keep-me")

        val sub = Files.createDirectory(root.resolve("sub"))
        Files.writeString(sub.resolve("delete.txt"), "12345")
        Files.createSymbolicLink(sub.resolve("link_to_outside"), outside)

        val summary = SafeFileOps.deleteRecursivelyNoFollow(sub)
        assertEquals(1, summary.deletedFiles)
        assertEquals(5L, summary.deletedBytes)
        assertEquals(1, summary.skippedSymlinks)
        assertTrue(Files.exists(outsideSecret))
    }
}
