package io.github.nrshafi.kerf.tools.media

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaShareHelperTest {

    @Test
    fun resolvesSingleTypeMimeForImagesVideosAndAudio() {
        assertEquals("image/*", MediaShareHelper.resolveShareMimeType(listOf("/storage/emulated/0/Pictures/Kerf/a.jpg")))
        assertEquals(
            "image/*",
            MediaShareHelper.resolveShareMimeType(
                listOf(
                    "/storage/emulated/0/Pictures/Kerf/a.jpg",
                    "/storage/emulated/0/Pictures/Kerf/b.png",
                    "/storage/emulated/0/Pictures/Kerf/c.WEBP",
                ),
            ),
        )
        assertEquals(
            "video/*",
            MediaShareHelper.resolveShareMimeType(
                listOf(
                    "/storage/emulated/0/Movies/Kerf/clip.mp4",
                    "/storage/emulated/0/Movies/Kerf/clip2.webm",
                ),
            ),
        )
        assertEquals(
            "audio/*",
            MediaShareHelper.resolveShareMimeType(
                listOf(
                    "/storage/emulated/0/Music/Kerf/voice.m4a",
                    "/storage/emulated/0/Music/Kerf/track.ogg",
                ),
            ),
        )
    }

    @Test
    fun resolvesWildcardMimeForMixedOrUnknownBatches() {
        assertEquals(
            "*/*",
            MediaShareHelper.resolveShareMimeType(
                listOf(
                    "/storage/emulated/0/Pictures/Kerf/photo.jpg",
                    "/storage/emulated/0/Movies/Kerf/clip.mp4",
                ),
            ),
        )
        assertEquals(
            "*/*",
            MediaShareHelper.resolveShareMimeType(listOf("/storage/emulated/0/Download/archive.bin")),
        )
        assertEquals("*/*", MediaShareHelper.resolveShareMimeType(emptyList()))
    }

    @Test
    fun resolvesActionSendForSingleFileAndActionSendMultipleForBatch() {
        assertNull(MediaShareHelper.resolveShareSpec(emptyList()))

        val single = MediaShareHelper.resolveShareSpec(listOf("/storage/emulated/0/Pictures/Kerf/clean.jpg"))
        assertEquals(
            SharePayloadSpec(
                action = Intent.ACTION_SEND,
                mimeType = "image/*",
                itemCount = 1,
            ),
            single,
        )

        val multiSame = MediaShareHelper.resolveShareSpec(
            listOf(
                "/storage/emulated/0/Movies/Kerf/a.mp4",
                "/storage/emulated/0/Movies/Kerf/b.mp4",
            ),
        )
        assertEquals(
            SharePayloadSpec(
                action = Intent.ACTION_SEND_MULTIPLE,
                mimeType = "video/*",
                itemCount = 2,
            ),
            multiSame,
        )

        val multiMixed = MediaShareHelper.resolveShareSpec(
            listOf(
                "/storage/emulated/0/Pictures/Kerf/a.png",
                "/storage/emulated/0/Music/Kerf/b.m4a",
            ),
        )
        assertEquals(
            SharePayloadSpec(
                action = Intent.ACTION_SEND_MULTIPLE,
                mimeType = "*/*",
                itemCount = 2,
            ),
            multiMixed,
        )
    }

    @Test
    fun resolvesMimeForUrlEncodedSafDocumentUri() {
        val sdCardUri = "content://com.android.externalstorage.documents/document/1234-5678%3ADCIM%2Fphoto.jpg"
        assertEquals("image/*", MediaShareHelper.resolveTopLevelMimeForPath(sdCardUri))
        assertEquals(
            SharePayloadSpec(
                action = Intent.ACTION_SEND,
                mimeType = "image/*",
                itemCount = 1,
            ),
            MediaShareHelper.resolveShareSpec(listOf(sdCardUri)),
        )
    }
}
