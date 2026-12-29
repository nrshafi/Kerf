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
        val appLargeCodeCache = Files.createDirectories(dataRoot.resolve("com.example.large/code_cache"))
        Files.write(appLargeCodeCache.resolve("shader.bin"), ByteArray(300))
        Files.createSymbolicLink(appLargeCodeCache.resolve("link_code"), outside)
        val appLargeFiles = Files.createDirectories(dataRoot.resolve("com.example.large/files"))
        val appLargeData = appLargeFiles.resolve("user_doc.txt")
        Files.writeString(appLargeData, "important")
        Files.createSymbolicLink(dataRoot.resolve("com.example.large/cache/link_out"), outside)

        // App with only code_cache
        val appCodeOnly = Files.createDirectories(dataRoot.resolve("com.example.codeonly/code_cache"))
        Files.write(appCodeOnly.resolve("dex.opt"), ByteArray(250))

        // Empty cache should not appear
        Files.createDirectories(dataRoot.resolve("com.example.empty/cache"))

        val scanned = PublicCachePathValidator.scanCachesUnder(dataRoot)
        assertEquals(
            listOf("com.example.large", "com.example.codeonly", "com.example.small"),
            scanned.map { it.packageName },
        )
        assertEquals(1200L, scanned[0].cacheBytes)
        assertEquals(2, scanned[0].fileCount)
        assertEquals(250L, scanned[1].cacheBytes)

        val encoded = PublicCachePathValidator.encodeRecords(scanned)
        val decoded = PublicCachePathValidator.decodeRecords(encoded)
        assertEquals(scanned, decoded)

        val reclaimed = PublicCachePathValidator.deleteCacheContents(
            dataRoot,
            listOf("com.example.large", "../evil"),
        )
        assertEquals(1200L, reclaimed)
        assertTrue(Files.isDirectory(dataRoot.resolve("com.example.large/cache")))
        assertTrue(Files.isDirectory(appLargeCodeCache))
        assertTrue(Files.exists(appLargeData))
        assertTrue(Files.exists(secret))
        assertTrue(Files.exists(appSmall.resolve("a.tmp")))
        assertTrue(Files.exists(appCodeOnly.resolve("dex.opt")))
    }
}
