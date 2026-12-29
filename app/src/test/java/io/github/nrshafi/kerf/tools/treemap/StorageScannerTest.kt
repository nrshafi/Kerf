package io.github.nrshafi.kerf.tools.treemap

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class StorageScannerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun scansNestedTreeSkipsSymlinksAndAggregatesDescending() = runTest {
        val root = tempFolder.newFolder("internal").toPath()
        val outside = tempFolder.newFolder("outside").toPath()
        Files.write(outside.resolve("huge.bin"), ByteArray(5000))

        val videos = Files.createDirectory(root.resolve("Videos"))
        Files.write(videos.resolve("clip.mp4"), ByteArray(1200))

        val docs = Files.createDirectory(root.resolve("Docs"))
        Files.write(docs.resolve("a.txt"), ByteArray(300))
        Files.write(docs.resolve("b.txt"), ByteArray(100))

        Files.createSymbolicLink(root.resolve("external_link"), outside)
        Files.createSymbolicLink(docs.resolve("file_link"), outside.resolve("huge.bin"))

        val scanner = StorageScanner(progressIntervalMs = 0L, rootDisplayName = "Internal")
        val result = scanner.scan(root)

        assertEquals(1600L, result.root.sizeBytes)
        assertEquals(3, result.root.fileCount)
        assertEquals(2, result.skippedCount)
        assertEquals(listOf("Videos", "Docs"), result.root.children.map { it.name })
        assertEquals(listOf("a.txt", "b.txt"), result.root.children[1].children.map { it.name })

        val pruned = StorageScanner.pruneNode(result.root, docs.resolve("a.txt").toString())
        assertEquals(1300L, pruned.sizeBytes)
        assertEquals(2, pruned.fileCount)
        assertNull(StorageScanner.findNodeByPath(pruned, docs.resolve("a.txt").toString()))
    }

    @Test
    fun deduplicatesHardlinkedRegularFiles() = runTest {
        val root = tempFolder.newFolder("hardlinks").toPath()
        val original = root.resolve("original.bin")
        Files.write(original, ByteArray(1024))
        val linked = root.resolve("hardlink.bin")
        val linkCreated = try {
            Files.createLink(linked, original)
            true
        } catch (_: Exception) {
            false
        }
        val result = StorageScanner(progressIntervalMs = 0L, rootDisplayName = "Internal").scan(root)
        if (linkCreated) {
            assertEquals(1024L, result.root.sizeBytes)
            assertEquals(1, result.root.fileCount)
        } else {
            assertEquals(1024L, result.root.sizeBytes)
        }
    }
}
