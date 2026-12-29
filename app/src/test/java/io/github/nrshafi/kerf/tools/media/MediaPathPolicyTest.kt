package io.github.nrshafi.kerf.tools.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class MediaPathPolicyTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun classifiesMimeAndFallbackExtensions() {
        assertEquals(MediaKind.IMAGE, MediaPathPolicy.classifyMime("image/jpeg"))
        assertEquals(MediaKind.VIDEO, MediaPathPolicy.classifyMime("video/mp4"))
        assertEquals(MediaKind.AUDIO, MediaPathPolicy.classifyMime("audio/ogg"))
        assertEquals(MediaKind.IMAGE, MediaPathPolicy.classifyMime(null, "shot.WEBP"))
        assertEquals(null, MediaPathPolicy.classifyMime("application/pdf", "doc.pdf"))
    }

    @Test
    fun resolvesNonDestructiveKerfOutputsWithCollisionSuffixes() {
        val extRoot = tempFolder.newFolder("external").toPath()
        val imagesDir = Files.createDirectories(extRoot.resolve("Pictures/Kerf"))
        Files.writeString(imagesDir.resolve("vacation_kerf.jpg"), "existing")

        val reserved = mutableSetOf<String>()
        val first = MediaPathPolicy.resolveNonDestructiveOutput(
            externalStorageRoot = extRoot,
            kind = MediaKind.IMAGE,
            sourceDisplayName = "vacation.jpeg",
            targetExtension = "jpg",
            reservedPaths = reserved,
        )
        val second = MediaPathPolicy.resolveNonDestructiveOutput(
            externalStorageRoot = extRoot,
            kind = MediaKind.IMAGE,
            sourceDisplayName = "vacation.jpeg",
            targetExtension = "jpg",
            reservedPaths = reserved,
        )

        assertTrue(first.toString().endsWith("Pictures/Kerf/vacation_kerf (1).jpg"))
        assertTrue(second.toString().endsWith("Pictures/Kerf/vacation_kerf (2).jpg"))
        assertEquals("Movies/Kerf", MediaPathPolicy.outputSubdirForKind(MediaKind.VIDEO))
        assertEquals("Music/Kerf", MediaPathPolicy.outputSubdirForKind(MediaKind.AUDIO))
    }

    @Test
    fun overwriteEligibilityRejectsReadOnlyAndFormatChanges() {
        val readOnlyItem = MediaInputItem(
            uriString = "content://other/1",
            displayName = "a.jpg",
            mimeType = "image/jpeg",
            kind = MediaKind.IMAGE,
            sizeBytes = 100L,
            writableLocalPath = null,
        )
        val readOnlyResult = MediaPathPolicy.evaluateOverwriteEligibility(
            inputs = listOf(readOnlyItem),
            hasAllFilesAccess = true,
            outputExtensionFor = { "jpg" },
        )
        assertFalse(readOnlyResult.allowed)

        val localItem = readOnlyItem.copy(writableLocalPath = "/storage/emulated/0/DCIM/a.jpg")
        val extChangeResult = MediaPathPolicy.evaluateOverwriteEligibility(
            inputs = listOf(localItem),
            hasAllFilesAccess = true,
            outputExtensionFor = { "webp" },
        )
        assertFalse(extChangeResult.allowed)

        val validResult = MediaPathPolicy.evaluateOverwriteEligibility(
            inputs = listOf(localItem),
            hasAllFilesAccess = true,
            outputExtensionFor = { "jpg" },
        )
        assertTrue(validResult.allowed)
    }
}
