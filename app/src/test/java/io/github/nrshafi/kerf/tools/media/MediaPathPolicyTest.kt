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
        assertEquals(MediaKind.IMAGE, MediaPathPolicy.classifyMime(null, "photo.AVIF"))
        assertEquals(MediaKind.VIDEO, MediaPathPolicy.classifyMime("video/mp4"))
        assertEquals(MediaKind.AUDIO, MediaPathPolicy.classifyMime("audio/ogg"))
        assertEquals(MediaKind.IMAGE, MediaPathPolicy.classifyMime(null, "shot.WEBP"))
        assertEquals(null, MediaPathPolicy.classifyMime("application/pdf", "doc.pdf"))
    }

    @Test
    fun preservesIsoBmffExtensionsInLosslessStripMode() {
        val heic = MediaInputItem("content://a", "photo.HEIC", "image/heic", MediaKind.IMAGE, 100L)
        val avif = MediaInputItem("content://b", "photo.avif", "image/avif", MediaKind.IMAGE, 100L)
        val mov = MediaInputItem("content://c", "clip.MOV", "video/quicktime", MediaKind.VIDEO, 1000L)
        val m4a = MediaInputItem("content://d", "note.m4a", "audio/mp4", MediaKind.AUDIO, 500L)
        val webm = MediaInputItem("content://e", "clip.webm", "video/webm", MediaKind.VIDEO, 500L)

        assertEquals("heic", MediaPathPolicy.targetExtensionForImage(heic, ImageOperationMode.STRIP_EXIF_ONLY, ImageOutputFormat.JPEG))
        assertEquals("avif", MediaPathPolicy.targetExtensionForImage(avif, ImageOperationMode.STRIP_EXIF_ONLY, ImageOutputFormat.JPEG))
        assertEquals("mov", MediaPathPolicy.targetExtensionForVideo(mov, VideoAudioPreset.STRIP_METADATA_ONLY))
        assertEquals("m4a", MediaPathPolicy.targetExtensionForVideo(m4a, VideoAudioPreset.STRIP_METADATA_ONLY))
        assertEquals("mp4", MediaPathPolicy.targetExtensionForVideo(webm, VideoAudioPreset.STRIP_METADATA_ONLY))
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

    @Test
    fun resolvesPrimaryExternalDocumentUriAndRejectsTraversal() {
        val extRoot = tempFolder.newFolder("emulated0").toPath()
        val expected = extRoot.resolve("DCIM/Camera/shot.jpg").toString()

        assertEquals(
            expected,
            MediaPathPolicy.resolvePrimaryExternalDocumentPath(
                "content://com.android.externalstorage.documents/document/primary%3ADCIM%2FCamera%2Fshot.jpg",
                extRoot,
            ),
        )
        assertEquals(
            expected,
            MediaPathPolicy.resolvePrimaryExternalDocumentPath(
                "content://com.android.externalstorage.documents/document/primary:DCIM/Camera/shot.jpg?foo=1",
                extRoot,
            ),
        )
        assertEquals(
            null,
            MediaPathPolicy.resolvePrimaryExternalDocumentPath(
                "content://com.android.externalstorage.documents/document/primary%3A..%2Fsecret.jpg",
                extRoot,
            ),
        )
        assertEquals(
            null,
            MediaPathPolicy.resolvePrimaryExternalDocumentPath(
                "content://com.android.externalstorage.documents/document/1234-5678%3ADCIM%2Fshot.jpg",
                extRoot,
            ),
        )
    }

    @Test
    fun safSdCardImageAllowsWriteBackWithoutAllFilesAccessWhenExtensionMatches() {
        val sdCardUri = "content://com.android.externalstorage.documents/document/1234-5678%3ADCIM%2Fshot.jpg"
        assertTrue(MediaPathPolicy.isSafDocumentUri(sdCardUri))
        assertFalse(MediaPathPolicy.isSafDocumentUri("content://media/external/images/media/42"))

        val sdCardItem = MediaInputItem(
            uriString = sdCardUri,
            displayName = "shot.jpg",
            mimeType = "image/jpeg",
            kind = MediaKind.IMAGE,
            sizeBytes = 500_000L,
            writableLocalPath = null,
            canSafWriteBack = true,
        )

        val eligible = MediaPathPolicy.evaluateOverwriteEligibility(
            inputs = listOf(sdCardItem),
            hasAllFilesAccess = false,
            outputExtensionFor = { "jpg" },
        )
        assertTrue(eligible.allowed)

        val extChanged = MediaPathPolicy.evaluateOverwriteEligibility(
            inputs = listOf(sdCardItem),
            hasAllFilesAccess = false,
            outputExtensionFor = { "webp" },
        )
        assertFalse(extChanged.allowed)

        assertEquals(
            MediaOutputWriteRoute.SAF_WRITE_BACK,
            MediaPathPolicy.resolveWriteRoute(sdCardItem, overwriteRequested = true, hasAllFilesAccess = false),
        )
        assertEquals(
            MediaOutputWriteRoute.NON_DESTRUCTIVE_COPY,
            MediaPathPolicy.resolveWriteRoute(sdCardItem, overwriteRequested = false, hasAllFilesAccess = false),
        )
    }
}
