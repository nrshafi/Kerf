package io.github.nrshafi.kerf.core.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Paths

class TrashManagerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createManager(
        nowRef: () -> Long,
    ): Triple<TrashManager, java.nio.file.Path, java.nio.file.Path> {
        val volumeRoot = tempFolder.newFolder("volume").toPath()
        val appFiles = tempFolder.newFolder("app_files").toPath()
        val trashRoot = volumeRoot.resolve(TrashManager.TRASH_DIR_NAME)
        val manager = TrashManager(
            manifestPath = appFiles.resolve("trash_manifest.json"),
            trashRootForPath = { trashRoot },
            clockMillis = nowRef,
        )
        return Triple(manager, volumeRoot, trashRoot)
    }

    @Test
    fun moveFileAndDirectoryCreatesNomediaTracksSizeAndRestores() {
        var now = 1_700_000_000_000L
        val (manager, volumeRoot, trashRoot) = createManager { now }

        val photos = Files.createDirectories(volumeRoot.resolve("DCIM"))
        val photo = photos.resolve("family.jpg")
        val photoBytes = ByteArray(1500) { it.toByte() }
        Files.write(photo, photoBytes)

        val folder = Files.createDirectories(volumeRoot.resolve("OldAlbum"))
        Files.write(folder.resolve("a.txt"), ByteArray(200))
        Files.write(folder.resolve("b.txt"), ByteArray(300))

        val movedFile = manager.moveToTrash(photo) as TrashMoveResult.Moved
        assertFalse(Files.exists(photo))
        assertTrue(Files.exists(trashRoot.resolve(TrashManager.NOMEDIA_FILE)))
        assertTrue(Paths.get(movedFile.entry.trashedPath).startsWith(trashRoot))
        assertEquals(1500L, manager.totalSizeBytes())

        now += 1000L
        val movedDir = manager.moveToTrash(folder) as TrashMoveResult.Moved
        assertFalse(Files.exists(folder))
        assertTrue(movedDir.entry.isDirectory)
        assertEquals(2, movedDir.entry.fileCount)
        assertEquals(2000L, manager.totalSizeBytes())

        val restoredFile = manager.restore(movedFile.entry.id) as TrashRestoreResult.Restored
        assertFalse(restoredFile.renamedDueToCollision)
        assertEquals(photo.toAbsolutePath().normalize().toString(), restoredFile.restoredPath)
        assertArrayEquals(photoBytes, Files.readAllBytes(photo))

        val restoredDir = manager.restore(movedDir.entry.id) as TrashRestoreResult.Restored
        assertFalse(restoredDir.renamedDueToCollision)
        assertTrue(Files.isRegularFile(folder.resolve("a.txt")))
        assertTrue(Files.isRegularFile(folder.resolve("b.txt")))
        assertEquals(0L, manager.totalSizeBytes())
    }

    @Test
    fun restoreNeverOverwritesExistingFileOnNameCollision() {
        val (manager, volumeRoot, _) = createManager { 1_700_000_000_000L }
        val docs = Files.createDirectories(volumeRoot.resolve("Docs"))
        val original = docs.resolve("report.pdf")
        val oldContent = "original-report-bytes".toByteArray()
        val newContent = "replacement-report-bytes".toByteArray()
        Files.write(original, oldContent)

        val moved = manager.moveToTrash(original) as TrashMoveResult.Moved
        Files.write(original, newContent)

        val restored = manager.restore(moved.entry.id) as TrashRestoreResult.Restored
        assertTrue(restored.renamedDueToCollision)
        assertEquals(docs.resolve("report (1).pdf").toAbsolutePath().normalize().toString(), restored.restoredPath)
        assertArrayEquals(newContent, Files.readAllBytes(original))
        assertArrayEquals(oldContent, Files.readAllBytes(Paths.get(restored.restoredPath)))
    }

    @Test
    fun rejectsSymlinksTrashRootAndVolumeAncestors() {
        val (manager, volumeRoot, trashRoot) = createManager { 1_700_000_000_000L }
        val outside = tempFolder.newFolder("outside").toPath()
        val secretFile = outside.resolve("secret.txt")
        Files.write(secretFile, "keep-me".toByteArray())

        val fileLink = volumeRoot.resolve("link.txt")
        val dirLink = volumeRoot.resolve("dir_link")
        Files.createSymbolicLink(fileLink, secretFile)
        Files.createSymbolicLink(dirLink, outside)

        assertTrue(manager.moveToTrash(fileLink) is TrashMoveResult.SkippedSymlink)
        assertTrue(manager.moveToTrash(dirLink) is TrashMoveResult.SkippedSymlink)
        assertTrue(Files.exists(secretFile))

        val realFile = volumeRoot.resolve("real.txt")
        Files.write(realFile, "ok".toByteArray())
        val moved = manager.moveToTrash(realFile) as TrashMoveResult.Moved
        assertTrue(manager.moveToTrash(Paths.get(moved.entry.trashedPath)) is TrashMoveResult.Rejected)
        assertTrue(manager.moveToTrash(trashRoot) is TrashMoveResult.Rejected)
        assertTrue(manager.moveToTrash(volumeRoot) is TrashMoveResult.Rejected)
    }

    @Test
    fun permanentDeleteEmptyTrashAndThirtyDayPurgePreserveNomedia() {
        val baseTime = 1_700_000_000_000L
        var now = baseTime
        val dayMs = 24L * 60L * 60L * 1000L
        val (manager, volumeRoot, trashRoot) = createManager { now }

        val fOld31 = volumeRoot.resolve("old31.bin").also { Files.write(it, ByteArray(100)) }
        val fOld30 = volumeRoot.resolve("old30.bin").also { Files.write(it, ByteArray(200)) }
        val fKeep29 = volumeRoot.resolve("keep29.bin").also { Files.write(it, ByteArray(400)) }

        manager.moveToTrash(fOld31)
        now = baseTime + dayMs
        manager.moveToTrash(fOld30)
        now = baseTime + 2L * dayMs
        val keep29 = (manager.moveToTrash(fKeep29) as TrashMoveResult.Moved).entry

        now = baseTime + 31L * dayMs
        val purge = manager.purgeExpired()
        assertEquals(2, purge.purgedCount)
        assertEquals(300L, purge.freedBytes)
        assertEquals(listOf(keep29.id), manager.listEntries().map { it.id })
        assertTrue(Files.exists(trashRoot.resolve(TrashManager.NOMEDIA_FILE)))

        val fManual = volumeRoot.resolve("manual.bin").also { Files.write(it, ByteArray(50)) }
        val manual = (manager.moveToTrash(fManual) as TrashMoveResult.Moved).entry
        val delOne = manager.permanentlyDelete(setOf(manual.id))
        assertEquals(1, delOne.purgedCount)
        assertEquals(50L, delOne.freedBytes)
        assertTrue(Files.exists(trashRoot.resolve(TrashManager.NOMEDIA_FILE)))

        val emptied = manager.emptyTrash()
        assertEquals(1, emptied.purgedCount)
        assertEquals(400L, emptied.freedBytes)
        assertTrue(manager.listEntries().isEmpty())
        assertTrue(Files.exists(trashRoot.resolve(TrashManager.NOMEDIA_FILE)))
    }
}
