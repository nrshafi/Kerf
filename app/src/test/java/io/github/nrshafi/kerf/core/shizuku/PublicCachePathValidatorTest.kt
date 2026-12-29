package io.github.nrshafi.kerf.core.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class PublicCachePathValidatorTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun rejectsTraversalAndMalformedPackageNames() {
        assertTrue(PublicCachePathValidator.isValidPackageName("io.github.nrshafi.kerf"))
        assertTrue(PublicCachePathValidator.isValidPackageName("com.example.app_1"))
        assertFalse(PublicCachePathValidator.isValidPackageName(""))
        assertFalse(PublicCachePathValidator.isValidPackageName(".."))
        assertFalse(PublicCachePathValidator.isValidPackageName("com.evil..app"))
        assertFalse(PublicCachePathValidator.isValidPackageName("com/evil/app"))
        assertFalse(PublicCachePathValidator.isValidPackageName(".hidden.pkg"))
        assertFalse(PublicCachePathValidator.isValidPackageName("com.evil.app "))

        val root = tempFolder.newFolder("data").toPath()
        assertNull(PublicCachePathValidator.resolveSafeCacheDir(root, "../system"))
    }

    @Test
    fun scansSortsDescendingAndDeletesOnlyCacheContentsPreservingFilesAndSymlinks() {
        val dataRoot = tempFolder.newFolder("android_data").toPath()
        val outside = tempFolder.newFolder("outside").toPath()
        val secret = outside.resolve("keep.dat")
        Files.write(secret, ByteArray(400))

        val appSmall = Files.createDirectories(dataRoot.resolve("com.example.small/cache"))
        Files.write(appSmall.resolve("a.tmp"), ByteArray(100))

        val appLarge = Files.createDirectories(dataRoot.resolve("com.example.large/cache/sub"))
        Files.write(appLarge.resolve("big.bin"), ByteArray(900))
        val appLargeFiles = Files.createDirectories(dataRoot.resolve("com.example.large/files"))
        val appLargeData = appLargeFiles.resolve("user_doc.txt")
        Files.writeString(appLargeData, "important")
        Files.createSymbolicLink(dataRoot.resolve("com.example.large/cache/link_out"), outside)

        // Empty cache should not appear
        Files.createDirectories(dataRoot.resolve("com.example.empty/cache"))

        val scanned = PublicCachePathValidator.scanCachesUnder(dataRoot)
        assertEquals(listOf("com.example.large", "com.example.small"), scanned.map { it.packageName })
        assertEquals(900L, scanned[0].cacheBytes)
        assertEquals(1, scanned[0].fileCount)

        val encoded = PublicCachePathValidator.encodeRecords(scanned)
        val decoded = PublicCachePathValidator.decodeRecords(encoded)
        assertEquals(scanned, decoded)

        val reclaimed = PublicCachePathValidator.deleteCacheContents(
            dataRoot,
            listOf("com.example.large", "../evil"),
        )
        assertEquals(900L, reclaimed)
        assertTrue(Files.isDirectory(dataRoot.resolve("com.example.large/cache")))
        assertTrue(Files.exists(appLargeData))
        assertTrue(Files.exists(secret))
        assertTrue(Files.exists(appSmall.resolve("a.tmp")))
    }
}
