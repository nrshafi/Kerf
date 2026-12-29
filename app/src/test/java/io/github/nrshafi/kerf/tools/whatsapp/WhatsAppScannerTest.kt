package io.github.nrshafi.kerf.tools.whatsapp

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

class WhatsAppScannerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun discoversPersonalAndBusinessRootsGroupsItemsAndSkipsNomediaAndSymlinks() = runTest {
        val storageRoot = tempFolder.newFolder("storage").toPath()
        val dayMs = 24L * 60L * 60L * 1000L
        val now = 1_750_000_000_000L

        // Personal modern root
        val personalImagesSent = Files.createDirectories(
            storageRoot.resolve("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent"),
        )
        val sentPhoto = personalImagesSent.resolve("IMG-sent.jpg").also { Files.write(it, ByteArray(1000)) }
        Files.setLastModifiedTime(sentPhoto, FileTime.fromMillis(now - 400L * dayMs))
        Files.write(personalImagesSent.resolve(".nomedia"), ByteArray(0))

        // Personal legacy root voice note
        val legacyVoice = Files.createDirectories(
            storageRoot.resolve("WhatsApp/Media/WhatsApp Voice Notes/202612"),
        )
        val voice = legacyVoice.resolve("PTT-001.opus").also { Files.write(it, ByteArray(500)) }
        Files.setLastModifiedTime(voice, FileTime.fromMillis(now - 10L * dayMs))

        // Business modern root large video + small video
        val bizVideos = Files.createDirectories(
            storageRoot.resolve("Android/media/com.whatsapp.w4b/WhatsApp Business/Media/WhatsApp Business Video"),
        )
        val bigVideo = bizVideos.resolve("big.mp4").also { Files.write(it, ByteArray(12 * 1024 * 1024)) }
        Files.setLastModifiedTime(bigVideo, FileTime.fromMillis(now - 200L * dayMs))

        val smallVideo = bizVideos.resolve("small.mp4").also { Files.write(it, ByteArray(2 * 1024 * 1024)) }
        Files.setLastModifiedTime(smallVideo, FileTime.fromMillis(now - 100L * dayMs))

        // Business legacy doc
        val bizDocs = Files.createDirectories(
            storageRoot.resolve("WhatsApp Business/Media/WhatsApp Business Documents"),
        )
        val doc = bizDocs.resolve("invoice.pdf").also { Files.write(it, ByteArray(300)) }
        Files.setLastModifiedTime(doc, FileTime.fromMillis(now - 45L * dayMs))

        // Symlink must be skipped
        val outside = tempFolder.newFolder("outside").toPath()
        val extFile = outside.resolve("secret.mp4").also { Files.write(it, ByteArray(1024)) }
        Files.createSymbolicLink(bizVideos.resolve("link.mp4"), extFile)

        val result = WhatsAppScanner(clockMillis = { now }).scan(storageRoot)

        assertEquals(setOf(WhatsAppAccount.PERSONAL, WhatsAppAccount.BUSINESS), result.detectedAccounts)
        assertEquals(4, result.scannedRoots.size)
        assertEquals(5, result.items.size)
        assertTrue(result.items.none { it.name == ".nomedia" })
        assertTrue(result.items.none { it.name == "link.mp4" })

        val sent = WhatsAppCleanupFilters.filterItems(
            items = result.items,
            accountFilter = null,
            tab = WhatsAppCleanupTab.SENT_COPIES,
        )
        assertEquals(listOf("IMG-sent.jpg"), sent.map { it.name })

        val videos10Mb = WhatsAppCleanupFilters.filterItems(
            items = result.items,
            accountFilter = WhatsAppAccount.BUSINESS,
            tab = WhatsAppCleanupTab.LARGE_VIDEOS,
            largeVideoMinBytes = 10L * 1024L * 1024L,
        )
        assertEquals(listOf("big.mp4"), videos10Mb.map { it.name })

        val videos1Mb = WhatsAppCleanupFilters.filterItems(
            items = result.items,
            accountFilter = WhatsAppAccount.BUSINESS,
            tab = WhatsAppCleanupTab.LARGE_VIDEOS,
            largeVideoMinBytes = 1L * 1024L * 1024L,
        )
        assertEquals(listOf("big.mp4", "small.mp4"), videos1Mb.map { it.name })

        val voiceNotes = WhatsAppCleanupFilters.filterItems(
            items = result.items,
            accountFilter = null,
            tab = WhatsAppCleanupTab.VOICE_NOTES,
        )
        assertEquals(listOf("PTT-001.opus"), voiceNotes.map { it.name })

        // Verify all 5 age buckets
        assertEquals(WhatsAppAgeBucket.OVER_1_YEAR, result.items.first { it.name == "IMG-sent.jpg" }.ageBucket)
        assertEquals(WhatsAppAgeBucket.SIX_TO_TWELVE_MONTHS, result.items.first { it.name == "big.mp4" }.ageBucket)
        assertEquals(WhatsAppAgeBucket.THREE_TO_SIX_MONTHS, result.items.first { it.name == "small.mp4" }.ageBucket)
        assertEquals(WhatsAppAgeBucket.ONE_TO_THREE_MONTHS, result.items.first { it.name == "invoice.pdf" }.ageBucket)
        assertEquals(WhatsAppAgeBucket.UNDER_30_DAYS, result.items.first { it.name == "PTT-001.opus" }.ageBucket)

        val oldOnly = WhatsAppCleanupFilters.filterItems(
            items = result.items,
            accountFilter = null,
            tab = WhatsAppCleanupTab.BY_AGE,
            ageBucketFilter = WhatsAppAgeBucket.OVER_1_YEAR,
        )
        assertEquals(listOf("IMG-sent.jpg"), oldOnly.map { it.name })
    }

    @Test
    fun defaultsToEmptySelectionAndDeletesRouteSafelyToTrashWithRestore() = runTest {
        val loaded = WhatsAppUiState.Loaded(
            allItems = emptyList(),
            detectedAccounts = emptySet(),
            scannedRoots = emptyList(),
            skippedCount = 0,
        )
        assertTrue(loaded.selectedPaths.isEmpty())

        val storageRoot = tempFolder.newFolder("wa_trash").toPath()
        val appFiles = tempFolder.newFolder("app_files").toPath()
        val trashRoot = storageRoot.resolve(TrashManager.TRASH_DIR_NAME)
        val trashManager = TrashManager(
            manifestPath = appFiles.resolve("trash_manifest.json"),
            trashRootForPath = { trashRoot },
        )

        val sentDir = Files.createDirectories(
            storageRoot.resolve("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/Sent"),
        )
        val sentFile = sentDir.resolve("sent.jpg").also { Files.write(it, ByteArray(256)) }

        val moved = trashManager.moveToTrash(sentFile) as TrashMoveResult.Moved
        assertFalse(Files.exists(sentFile))
        assertTrue(Files.exists(Paths.get(moved.entry.trashedPath)))

        val restored = trashManager.restore(moved.entry.id) as TrashRestoreResult.Restored
        assertFalse(restored.renamedDueToCollision)
        assertTrue(Files.exists(sentFile))
    }
}
