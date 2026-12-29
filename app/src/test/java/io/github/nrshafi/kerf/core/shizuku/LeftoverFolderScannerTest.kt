package io.github.nrshafi.kerf.core.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class LeftoverFolderScannerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun scansAndroidDataObbMediaAndSkipsInstalledPackages() {
        val root = tempFolder.newFolder("storage").toPath()
        val oldData = root.resolve("Android/data/com.example.removed")
        val installedData = root.resolve("Android/data/com.example.kept")
        val oldObb = root.resolve("Android/obb/com.game.removed")
        val oldMedia = root.resolve("Android/media/com.chat.removed")
        Files.createDirectories(oldData)
        Files.createDirectories(installedData)
        Files.createDirectories(oldObb)
        Files.createDirectories(oldMedia)
        Files.write(oldData.resolve("a.bin"), ByteArray(100))
        Files.write(installedData.resolve("b.bin"), ByteArray(200))
        Files.write(oldObb.resolve("main.obb"), ByteArray(300))
        Files.write(oldMedia.resolve("note.ogg"), ByteArray(400))

        val payload = LeftoverFolderScanner.scanAndroidSubdirs(
            storageRoot = root,
            installedPackages = setOf("com.example.kept"),
            viaShizuku = true,
        )

        assertTrue(payload.blockedPaths.isEmpty())
        assertEquals(3, payload.items.size)
        val byPkg = payload.items.associateBy { it.matchedPackage }
        assertEquals(LeftoverScope.ANDROID_DATA, byPkg["com.example.removed"]?.scope)
        assertEquals(LeftoverScope.ANDROID_OBB, byPkg["com.game.removed"]?.scope)
        assertEquals(LeftoverScope.ANDROID_MEDIA, byPkg["com.chat.removed"]?.scope)
        assertTrue(payload.items.all { it.confidence == MatchConfidence.HIGH })
        assertTrue(payload.items.all { it.requiresShizuku })
        assertFalse(byPkg.containsKey("com.example.kept"))
    }

    @Test
    fun topLevelLabelsMatchesUncertainAndSkipsProtectedFolders() {
        val root = tempFolder.newFolder("top").toPath()
        val dcim = root.resolve("DCIM")
        val trash = root.resolve(".KerfTrash")
        val hidden = root.resolve(".secret.pkg")
        val pkgDir = root.resolve("com.old.reader")
        val knownDir = root.resolve("SHAREit")
        val installedKnown = root.resolve("CapCut")
        listOf(dcim, trash, hidden, pkgDir, knownDir, installedKnown).forEach { Files.createDirectories(it) }
        Files.write(pkgDir.resolve("cache.dat"), ByteArray(120))
        Files.write(knownDir.resolve("file.dat"), ByteArray(80))
        Files.write(installedKnown.resolve("draft.dat"), ByteArray(90))

        val payload = LeftoverFolderScanner.scanTopLevelLeftovers(
            storageRoot = root,
            installedPackages = setOf("com.lemon.lvoverseas"),
        )

        assertEquals(2, payload.items.size)
        assertTrue(payload.items.all { it.scope == LeftoverScope.TOP_LEVEL })
        assertTrue(payload.items.all { it.confidence == MatchConfidence.UNCERTAIN })
        assertTrue(payload.items.all { !it.requiresShizuku })
        val names = payload.items.map { it.folderName }.toSet()
        assertEquals(setOf("com.old.reader", "SHAREit"), names)
    }

    @Test
    fun skipsSymlinksAndExcludedPaths() {
        val root = tempFolder.newFolder("safe").toPath()
        val targetOutside = tempFolder.newFolder("outside").toPath()
        Files.write(targetOutside.resolve("precious.bin"), ByteArray(50))

        val dataRoot = root.resolve("Android/data")
        val excludedDir = dataRoot.resolve("com.example.excluded")
        val allowedDir = dataRoot.resolve("com.example.allowed")
        Files.createDirectories(excludedDir)
        Files.createDirectories(allowedDir)
        Files.write(excludedDir.resolve("a.bin"), ByteArray(40))
        Files.write(allowedDir.resolve("b.bin"), ByteArray(60))
        Files.createSymbolicLink(dataRoot.resolve("com.example.symlink"), targetOutside)

        val payload = LeftoverFolderScanner.scanAndroidSubdirs(
            storageRoot = root,
            installedPackages = emptySet(),
            viaShizuku = false,
            isPathExcluded = { path -> path.startsWith(excludedDir.toAbsolutePath().normalize()) },
        )

        assertEquals(listOf("com.example.allowed"), payload.items.map { it.matchedPackage })
    }

    @Test
    fun deleteValidatedShizukuLeftoversRejectsTraversalAndOutsidePaths() {
        val root = tempFolder.newFolder("del").toPath()
        val safePkg = root.resolve("Android/obb/com.removed.game")
        val outside = root.resolve("DCIM/com.not.an.app")
        Files.createDirectories(safePkg)
        Files.createDirectories(outside)
        Files.write(safePkg.resolve("data.obb"), ByteArray(256))
        Files.write(outside.resolve("photo.jpg"), ByteArray(128))

        val traversal = root.resolve("Android/obb/../../DCIM/com.not.an.app").toString()
        val freed = LeftoverFolderScanner.deleteValidatedShizukuLeftovers(
            storageRoot = root,
            paths = listOf(safePkg.toString(), outside.toString(), traversal),
        )

        assertEquals(256L, freed)
        assertFalse(Files.exists(safePkg))
        assertTrue(Files.exists(outside.resolve("photo.jpg")))
    }
}
