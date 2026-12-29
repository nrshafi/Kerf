package io.github.nrshafi.kerf.tools.sorter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.time.Instant
import java.time.ZoneOffset

class SortPlannerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun matchesDefaultRulesAppliesYearMonthAndSkipsUnsafeFiles() {
        val downloads = tempFolder.newFolder("Download").toPath()
        val screenshots = tempFolder.newFolder("Screenshots").toPath()

        Files.writeString(downloads.resolve("report.pdf"), "pdf")
        Files.writeString(downloads.resolve("photo.JPG"), "jpg")
        Files.writeString(downloads.resolve("movie.mp4"), "mp4")
        Files.writeString(downloads.resolve("song.opus"), "opus")
        Files.writeString(downloads.resolve("backup.7z"), "7z")
        Files.writeString(downloads.resolve("app.apk"), "apk")

        // Pre-existing collision in destination
        val docsDir = Files.createDirectory(downloads.resolve("Documents"))
        Files.writeString(docsDir.resolve("report.pdf"), "old")

        // Must be skipped
        Files.writeString(downloads.resolve(".nomedia"), "")
        Files.writeString(downloads.resolve("file.crdownload"), "partial")
        Files.writeString(downloads.resolve("temp.part"), "partial")
        Files.createDirectory(downloads.resolve("ExistingFolder"))
        Files.createSymbolicLink(downloads.resolve("link.pdf"), docsDir.resolve("report.pdf"))

        val shot = screenshots.resolve("Screenshot_2026.png")
        Files.writeString(shot, "png")
        val dec2026 = Instant.parse("2026-12-15T10:00:00Z")
        Files.setLastModifiedTime(shot, FileTime.from(dec2026))

        val planner = SortPlanner(zoneId = ZoneOffset.UTC)
        val plan = planner.plan(
            sourceRoots = linkedMapOf(
                SortSourceId.DOWNLOADS to downloads,
                SortSourceId.SCREENSHOTS to screenshots,
            ),
            config = SorterConfig(),
        )

        assertEquals(7, plan.items.size)
        // 6 skipped: .nomedia, file.crdownload, temp.part, ExistingFolder, Documents, link.pdf
        assertEquals(6, plan.skippedCount)

        val destByFile = plan.items.associate { it.fileName to it.destinationPath }
        assertTrue(destByFile.getValue("report.pdf").endsWith("Documents/report (1).pdf"))
        assertTrue(destByFile.getValue("photo.JPG").endsWith("Images/photo.JPG"))
        assertTrue(destByFile.getValue("movie.mp4").endsWith("Videos/movie.mp4"))
        assertTrue(destByFile.getValue("song.opus").endsWith("Audio/song.opus"))
        assertTrue(destByFile.getValue("backup.7z").endsWith("Archives/backup.7z"))
        assertTrue(destByFile.getValue("app.apk").endsWith("Installers/app.apk"))
        assertTrue(destByFile.getValue("Screenshot_2026.png").endsWith("Screenshots/2026-12/Screenshot_2026.png"))
    }
}
