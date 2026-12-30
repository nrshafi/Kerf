package io.github.nrshafi.kerf.tools.nomedia

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoMediaEngineTest {
    @Test
    fun scanAndToggleRoundTripWorksAndProtectsSystemFolders() {
        val root = Files.createTempDirectory("kerf_nomedia_test_")
        try {
            val pics = Files.createDirectories(root.resolve("Pictures/Memes"))
            Files.write(pics.resolve("a.jpg"), ByteArray(10))
            Files.write(pics.resolve("b.png"), ByteArray(10))

            val hiddenDir = Files.createDirectories(root.resolve("Downloads/Stickers"))
            Files.createFile(hiddenDir.resolve(".nomedia"))

            val emptyDir = Files.createDirectories(root.resolve("Empty"))
            assertTrue(Files.exists(emptyDir))

            val vaultDir = Files.createDirectories(root.resolve("Documents/KerfVault"))
            Files.createFile(vaultDir.resolve(".nomedia"))

            val engine = NoMediaEngine()
            val scanned = engine.scan(root)
            assertEquals(3, scanned.size)
            assertTrue(scanned.first { it.displayPath == "Downloads/Stickers" }.hasNoMedia)
            assertFalse(scanned.first { it.displayPath == "Pictures/Memes" }.hasNoMedia)
            assertEquals(2, scanned.first { it.displayPath == "Pictures/Memes" }.mediaFileCount)
            assertTrue(scanned.first { it.displayPath == "Documents/KerfVault" }.isProtectedSystemOrKerf)

            val hideResult = engine.setHidden(pics, root, hide = true)
            assertTrue(hideResult is NoMediaToggleResult.Success)
            assertTrue(Files.exists(pics.resolve(".nomedia")))

            val showResult = engine.setHidden(pics, root, hide = false)
            assertTrue(showResult is NoMediaToggleResult.Success)
            assertFalse(Files.exists(pics.resolve(".nomedia")))

            assertTrue(engine.setHidden(root, root, hide = true) is NoMediaToggleResult.Rejected)
            assertTrue(engine.setHidden(vaultDir, root, hide = false) is NoMediaToggleResult.Rejected)
            assertTrue(Files.exists(vaultDir.resolve(".nomedia")))
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun refusesToDeleteOversizedNoMediaOrTouchSymlink() {
        val root = Files.createTempDirectory("kerf_nomedia_guard_")
        try {
            val folder = Files.createDirectories(root.resolve("Data"))
            val bigNoMedia = folder.resolve(".nomedia")
            Files.write(bigNoMedia, ByteArray(2048))

            val engine = NoMediaEngine()
            val result = engine.setHidden(folder, root, hide = false)
            assertTrue(result is NoMediaToggleResult.Rejected)
            assertTrue(Files.exists(bigNoMedia))

            val symFolder = Files.createDirectories(root.resolve("Sym"))
            val target = root.resolve("real.txt")
            Files.write(target, ByteArray(4))
            try {
                Files.createSymbolicLink(symFolder.resolve(".nomedia"), target)
                assertTrue(engine.setHidden(symFolder, root, hide = false) is NoMediaToggleResult.Rejected)
            } catch (_: UnsupportedOperationException) {
                // Skip symlink assertion on filesystems without symlink support.
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }
}
