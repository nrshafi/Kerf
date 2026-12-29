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

    @Test
    fun usesAllocatedDiskBlocksOverApparentSizeAndHandlesInlineZeroBlockFiles() = runTest {
        val root = tempFolder.newFolder("blocks").toPath()
        val smallPadded = root.resolve("small.txt")
        val sparse = root.resolve("sparse.img")
        val inlineTiny = root.resolve("inline.txt")
        Files.write(smallPadded, ByteArray(100))
        Files.write(sparse, ByteArray(10000))
        Files.write(inlineTiny, ByteArray(42))

        val fakeStats = mapOf(
            smallPadded.toAbsolutePath().normalize() to io.github.nrshafi.kerf.core.storage.FileStat(
                deviceId = 1L,
                inode = 10L,
                apparentSizeBytes = 100L,
                allocatedBlocks512 = 8L, // 4096 bytes allocated on 4K filesystem
                isSymbolicLink = false,
                isRegularFile = true,
                isDirectory = false,
                lastModifiedMillis = 1000L,
            ),
            sparse.toAbsolutePath().normalize() to io.github.nrshafi.kerf.core.storage.FileStat(
                deviceId = 1L,
                inode = 11L,
                apparentSizeBytes = 10_000_000L,
                allocatedBlocks512 = 8L, // 4096 bytes actually allocated
                isSymbolicLink = false,
                isRegularFile = true,
                isDirectory = false,
                lastModifiedMillis = 1000L,
            ),
            inlineTiny.toAbsolutePath().normalize() to io.github.nrshafi.kerf.core.storage.FileStat(
                deviceId = 1L,
                inode = 12L,
                apparentSizeBytes = 42L,
                allocatedBlocks512 = 0L, // inline tiny file -> falls back to st_size
                isSymbolicLink = false,
                isRegularFile = true,
                isDirectory = false,
                lastModifiedMillis = 1000L,
            ),
        )
        val provider = object : io.github.nrshafi.kerf.core.storage.FileStatProvider {
            override fun lstat(path: java.nio.file.Path) = fakeStats[path.toAbsolutePath().normalize()]
        }

        val result = StorageScanner(
            progressIntervalMs = 0L,
            rootDisplayName = "Internal",
            statProvider = provider,
        ).scan(root)

        assertEquals(4096L + 4096L + 42L, result.root.sizeBytes)
        assertEquals(3, result.root.fileCount)
    }

    @Test
    fun deduplicatesHardlinksByDeviceAndInodeAcrossPaths() = runTest {
        val root = tempFolder.newFolder("dev_ino").toPath()
        val a = root.resolve("a.bin")
        val b = root.resolve("b.bin")
        val c = root.resolve("c.bin")
        Files.write(a, ByteArray(10))
        Files.write(b, ByteArray(10))
        Files.write(c, ByteArray(10))

        val fakeStats = mapOf(
            a.toAbsolutePath().normalize() to io.github.nrshafi.kerf.core.storage.FileStat(
                deviceId = 100L,
                inode = 555L,
                apparentSizeBytes = 2048L,
                allocatedBlocks512 = 8L, // 4096 bytes
                isSymbolicLink = false,
                isRegularFile = true,
                isDirectory = false,
                lastModifiedMillis = 1000L,
            ),
            b.toAbsolutePath().normalize() to io.github.nrshafi.kerf.core.storage.FileStat(
                deviceId = 100L,
                inode = 555L, // Same (st_dev, st_ino) as a.bin -> deduplicated
                apparentSizeBytes = 2048L,
                allocatedBlocks512 = 8L,
                isSymbolicLink = false,
                isRegularFile = true,
                isDirectory = false,
                lastModifiedMillis = 1000L,
            ),
            c.toAbsolutePath().normalize() to io.github.nrshafi.kerf.core.storage.FileStat(
                deviceId = 200L,
                inode = 555L, // Different st_dev -> distinct file
                apparentSizeBytes = 2048L,
                allocatedBlocks512 = 8L,
                isSymbolicLink = false,
                isRegularFile = true,
                isDirectory = false,
                lastModifiedMillis = 1000L,
            ),
        )
        val provider = object : io.github.nrshafi.kerf.core.storage.FileStatProvider {
            override fun lstat(path: java.nio.file.Path) = fakeStats[path.toAbsolutePath().normalize()]
        }

        val result = StorageScanner(
            progressIntervalMs = 0L,
            rootDisplayName = "Internal",
            statProvider = provider,
        ).scan(root)

        assertEquals(8192L, result.root.sizeBytes)
        assertEquals(2, result.root.fileCount)
        assertEquals(1, result.skippedCount)
    }
}
