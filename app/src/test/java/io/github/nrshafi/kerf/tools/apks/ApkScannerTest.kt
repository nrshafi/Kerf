package io.github.nrshafi.kerf.tools.apks

import java.nio.file.Files
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkScannerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun classifiesApkInstallStatusesCorrectly() {
        assertEquals(ApkInstallStatus.CORRUPT, ApkScanner.classifyApkStatus(null, 10L))
        assertEquals(ApkInstallStatus.NOT_INSTALLED, ApkScanner.classifyApkStatus(5L, null))
        assertEquals(ApkInstallStatus.ALREADY_INSTALLED, ApkScanner.classifyApkStatus(10L, 10L))
        assertEquals(ApkInstallStatus.OLDER_STALE, ApkScanner.classifyApkStatus(9L, 10L))
        assertEquals(ApkInstallStatus.NEWER_UPDATE, ApkScanner.classifyApkStatus(11L, 10L))
    }

    @Test
    fun discoversApksSkippingTrashAndExclusions() {
        val root = tempFolder.newFolder("scan").toPath()
        val download = root.resolve("Download")
        val excluded = root.resolve("Download/Keep")
        val trash = root.resolve(".KerfTrash/items")
        Files.createDirectories(excluded)
        Files.createDirectories(trash)

        Files.write(download.resolve("app.apk"), byteArrayOf(1, 2))
        Files.write(download.resolve("notes.txt"), byteArrayOf(3))
        Files.write(excluded.resolve("keep.apk"), byteArrayOf(4))
        Files.write(trash.resolve("deleted.apk"), byteArrayOf(5))

        val scanner = ApkScanner(isPathExcluded = { it.startsWith(excluded.toAbsolutePath().normalize()) })
        val discovered = scanner.discoverApkPaths(listOf(download, root))

        assertEquals(1, discovered.size)
        assertEquals("app.apk", discovered.first().fileName.toString())
    }

    @Test
    fun sanitizesExportStemAndBundlesSplitApksIntoZip() {
        assertEquals("My_App_v1.2.3", ApkExporter.sanitizeExportStem("My App!", "1.2.3"))
        assertEquals("Kerf", ApkExporter.sanitizeExportStem("Kerf", null))

        val srcDir = tempFolder.newFolder("src").toPath()
        val outDir = tempFolder.newFolder("out").toPath()
        val base = srcDir.resolve("base.apk")
        val split = srcDir.resolve("split_config.arm64_v8a.apk")
        Files.write(base, "BASEDATA".toByteArray())
        Files.write(split, "SPLITDATA".toByteArray())

        val app = InstalledAppItem(
            packageName = "io.example.split",
            appLabel = "Split App",
            versionName = "2.0",
            versionCode = 20L,
            sourcePath = base.toString(),
            splitPaths = listOf(split.toString()),
            totalSizeBytes = 17L,
            isSystemApp = false,
        )
        val result = ApkExporter.exportToDirectory(app, outDir)
        assertTrue(result.isSplitBundle)
        assertTrue(result.outputPath.endsWith(".zip"))
        assertFalse(Files.size(java.nio.file.Paths.get(result.outputPath)) == 0L)

        ZipFile(result.outputPath).use { zf ->
            val names = zf.entries().toList().map { it.name }.sorted()
            assertEquals(listOf("base.apk", "split_config.arm64_v8a.apk"), names)
        }
    }
}
