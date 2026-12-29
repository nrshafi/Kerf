package io.github.nrshafi.kerf.tools.swipe

import io.github.nrshafi.kerf.core.storage.TrashManager
import io.github.nrshafi.kerf.core.storage.TrashMoveResult
import io.github.nrshafi.kerf.core.storage.TrashRestoreResult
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

class SwipeReviewTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun sessionStateSupportsSwipeLeftRightUndoAndUnmarkFromSummary() {
        val items = listOf(
            SwipePhotoItem("/s/p1.jpg", "p1.jpg", "/s", 100L, 3000L),
            SwipePhotoItem("/s/p2.jpg", "p2.jpg", "/s", 200L, 2000L),
            SwipePhotoItem("/s/p3.jpg", "p3.jpg", "/s", 300L, 1000L),
        )
        var state = SwipeSessionState(items = items)
        assertFalse(state.canUndo)
        assertEquals("p1.jpg", state.currentItem?.name)

        // Swipe left p1 (Trash), swipe right p2 (Keep), swipe left p3 (Trash)
        state = state.markTrash()
        state = state.markKeep()
        state = state.markTrash()
        assertTrue(state.isFinished)
        assertEquals(2, state.markedForTrash.size)
        assertEquals(400L, state.markedTrashBytes)
        assertEquals(1, state.keptCount)

        // Undo p3 -> back on p3
        state = state.undo()
        assertFalse(state.isFinished)
        assertEquals("p3.jpg", state.currentItem?.name)
        assertEquals(1, state.markedForTrash.size)
        assertEquals(100L, state.markedTrashBytes)

        // Undo p2 -> back on p2
        state = state.undo()
        assertEquals("p2.jpg", state.currentItem?.name)
        assertEquals(0, state.keptCount)

        // Re-swipe p2 left, unmark p1 from summary
        state = state.markTrash()
        state = state.unmarkFromSummary("/s/p1.jpg")
        assertEquals(listOf("p2.jpg"), state.markedForTrash.map { it.name })
        assertEquals(1, state.keptCount)
    }

    @Test
    fun scannerRespectsPresetsExclusionsSymlinksAndConfirmBeforeMoveInvariant() = runTest {
        val storageRoot = tempFolder.newFolder("storage").toPath()
        val appFiles = tempFolder.newFolder("app_files").toPath()
        val trashRoot = storageRoot.resolve(TrashManager.TRASH_DIR_NAME)
        val trashManager = TrashManager(
            manifestPath = appFiles.resolve("trash_manifest.json"),
            trashRootForPath = { trashRoot },
        )

        val cameraDir = Files.createDirectories(storageRoot.resolve("DCIM/Camera"))
        val oldPhoto = cameraDir.resolve("old.jpg").also { Files.write(it, ByteArray(120)) }
        val newPhoto = cameraDir.resolve("new.png").also { Files.write(it, ByteArray(240)) }
        Files.setLastModifiedTime(oldPhoto, FileTime.fromMillis(1_000L))
        Files.setLastModifiedTime(newPhoto, FileTime.fromMillis(5_000L))
        Files.write(cameraDir.resolve("note.txt"), ByteArray(50))
        Files.write(cameraDir.resolve(".hidden.jpg"), ByteArray(50))

        val excludedDir = Files.createDirectories(cameraDir.resolve("Private"))
        Files.write(excludedDir.resolve("secret.jpg"), ByteArray(100))

        val outside = tempFolder.newFolder("outside").toPath()
        val extPhoto = outside.resolve("ext.jpg").also { Files.write(it, ByteArray(300)) }
        Files.createSymbolicLink(cameraDir.resolve("link.jpg"), extPhoto)

        val scanner = SwipePhotoScanner(
            isPathExcluded = { p -> p.toAbsolutePath().normalize().startsWith(excludedDir.toAbsolutePath().normalize()) },
        )
        val scanned = scanner.scan(storageRoot, SwipePhotoPreset.CAMERA)
        assertEquals(listOf("new.png", "old.jpg"), scanned.map { it.name })

        // Confirm-before-move invariant: swiping in session does not touch disk
        var session = SwipeSessionState(items = scanned).markTrash().markKeep()
        assertTrue(Files.exists(newPhoto))
        assertTrue(Files.exists(oldPhoto))
        assertEquals(listOf("new.png"), session.markedForTrash.map { it.name })

        // Commit moves only staged photo to Trash and keeps the other untouched
        for (item in session.markedForTrash) {
            assertTrue(trashManager.moveToTrash(Paths.get(item.path)) is TrashMoveResult.Moved)
        }
        assertFalse(Files.exists(newPhoto))
        assertTrue(Files.exists(oldPhoto))

        val restored = trashManager.restore(trashManager.listEntries().first().id) as TrashRestoreResult.Restored
        assertFalse(restored.renamedDueToCollision)
        assertTrue(Files.exists(newPhoto))
    }
}
