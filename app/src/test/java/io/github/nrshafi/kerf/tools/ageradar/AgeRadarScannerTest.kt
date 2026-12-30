package io.github.nrshafi.kerf.tools.ageradar

import java.nio.file.Files
import java.nio.file.attribute.FileTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgeRadarScannerTest {
    private val dayMs = AgeRadarScanner.MILLIS_PER_DAY
    private val fixedNow = 1_760_000_000_000L

    @Test
    fun filtersBySizeAndAgeAndClassifiesCategories() {
        val tempRoot = Files.createTempDirectory("kerf_age_radar_test_")
        try {
            val oldLargeVideo = tempRoot.resolve("old_trip.mp4")
            Files.write(oldLargeVideo, ByteArray(1_200))
            Files.setLastModifiedTime(oldLargeVideo, FileTime.fromMillis(fixedNow - 120L * dayMs))

            val oldSmallFile = tempRoot.resolve("tiny.zip")
            Files.write(oldSmallFile, ByteArray(200))
            Files.setLastModifiedTime(oldSmallFile, FileTime.fromMillis(fixedNow - 200L * dayMs))

            val recentLargeFile = tempRoot.resolve("new_backup.zip")
            Files.write(recentLargeFile, ByteArray(2_000))
            Files.setLastModifiedTime(recentLargeFile, FileTime.fromMillis(fixedNow - 10L * dayMs))

            val oldLargeArchive = tempRoot.resolve("sub/archive.7z")
            Files.createDirectories(oldLargeArchive.parent)
            Files.write(oldLargeArchive, ByteArray(1_500))
            Files.setLastModifiedTime(oldLargeArchive, FileTime.fromMillis(fixedNow - 300L * dayMs))

            val trashDir = tempRoot.resolve(".KerfTrash")
            Files.createDirectories(trashDir)
            val trashedFile = trashDir.resolve("ignored.mp4")
            Files.write(trashedFile, ByteArray(5_000))
            Files.setLastModifiedTime(trashedFile, FileTime.fromMillis(fixedNow - 400L * dayMs))

            val excludedDir = tempRoot.resolve("KeepMe")
            Files.createDirectories(excludedDir)
            val excludedFile = excludedDir.resolve("keep.mkv")
            Files.write(excludedFile, ByteArray(5_000))
            Files.setLastModifiedTime(excludedFile, FileTime.fromMillis(fixedNow - 400L * dayMs))

            val scanner = AgeRadarScanner(
                isPathExcluded = { it.startsWith(excludedDir) },
                clockMillis = { fixedNow },
            )
            val result = scanner.scan(
                root = tempRoot,
                minSizeBytes = 1_000L,
                minAgeDays = 90,
            )

            assertEquals(2, result.items.size)
            assertEquals("archive.7z", result.items[0].name)
            assertEquals(AgeRadarCategory.ARCHIVES, result.items[0].category)
            assertEquals(300L, result.items[0].ageDays)
            assertEquals("old_trip.mp4", result.items[1].name)
            assertEquals(AgeRadarCategory.VIDEO, result.items[1].category)
            assertEquals(120L, result.items[1].ageDays)
            assertEquals(2_700L, result.totalBytes)
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }

    @Test
    fun sortOrdersAndCategoryClassificationWork() {
        val a = AgedFileItem("/a.mp4", "a.mp4", "/", 100L, 0L, 400L, AgeRadarCategory.VIDEO)
        val b = AgedFileItem("/b.zip", "b.zip", "/", 500L, 0L, 30L, AgeRadarCategory.ARCHIVES)
        val c = AgedFileItem("/c.apk", "c.apk", "/", 300L, 0L, 200L, AgeRadarCategory.APKS)

        assertEquals(listOf(b, c, a), AgeRadarScanner.sortItems(listOf(a, b, c), AgeRadarSort.LARGEST))
        assertEquals(listOf(a, c, b), AgeRadarScanner.sortItems(listOf(a, b, c), AgeRadarSort.OLDEST))
        assertEquals(listOf(c, a, b), AgeRadarScanner.sortItems(listOf(a, b, c), AgeRadarSort.IMPACT_SCORE))
        assertEquals(AgeRadarCategory.AUDIO, AgeRadarScanner.classifyCategory("track.opus"))
        assertEquals(AgeRadarCategory.DOCUMENTS, AgeRadarScanner.classifyCategory("notes.pdf"))
        assertEquals(AgeRadarCategory.IMAGES, AgeRadarScanner.classifyCategory("shot.heic"))
        assertEquals(AgeRadarCategory.OTHER, AgeRadarScanner.classifyCategory("blob.bin"))
        assertTrue(AgeRadarScanner.classifyCategory("app.XAPK") == AgeRadarCategory.APKS)
    }

    @Test
    fun skipsSymlinksSafely() {
        val tempRoot = Files.createTempDirectory("kerf_age_radar_sym_")
        try {
            val target = tempRoot.resolve("real.mp4")
            Files.write(target, ByteArray(1_500))
            Files.setLastModifiedTime(target, FileTime.fromMillis(fixedNow - 150L * dayMs))
            val symlink = tempRoot.resolve("link.mp4")
            try {
                Files.createSymbolicLink(symlink, target)
            } catch (_: UnsupportedOperationException) {
                return
            }

            val scanner = AgeRadarScanner(clockMillis = { fixedNow })
            val result = scanner.scan(tempRoot, minSizeBytes = 1_000L, minAgeDays = 90)
            assertEquals(1, result.items.size)
            assertEquals("real.mp4", result.items.first().name)
            assertEquals(1, result.skippedSymlinks)
        } finally {
            tempRoot.toFile().deleteRecursively()
        }
    }
}
