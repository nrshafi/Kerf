package io.github.nrshafi.kerf.core.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class FileShareHelperTest {
    @Test
    fun resolvesKnownMimeTypesAndFallback() {
        assertEquals("application/pdf", FileShareHelper.resolveMimeType("report.PDF"))
        assertEquals("image/png", FileShareHelper.resolveMimeType("page_01.png"))
        assertEquals("image/jpeg", FileShareHelper.resolveMimeType("photo.jpg"))
        assertEquals("image/jpeg", FileShareHelper.resolveMimeType("photo.jpeg"))
        assertEquals("image/webp", FileShareHelper.resolveMimeType("shot.webp"))
        assertEquals("application/zip", FileShareHelper.resolveMimeType("archive.zip"))
        assertEquals("application/vnd.android.package-archive", FileShareHelper.resolveMimeType("app.apk"))
        assertEquals("application/json", FileShareHelper.resolveMimeType("data.json"))
        assertEquals("application/xml", FileShareHelper.resolveMimeType("layout.xml"))
        assertEquals("text/csv", FileShareHelper.resolveMimeType("table.csv"))
        assertEquals("text/plain", FileShareHelper.resolveMimeType("notes.txt"))
        assertEquals("application/octet-stream", FileShareHelper.resolveMimeType("blob.unknown"))
        assertEquals("application/octet-stream", FileShareHelper.resolveMimeType("noext"))
    }

    @Test
    fun resolvesCommonMimeTypeForBatches() {
        assertEquals("application/octet-stream", FileShareHelper.resolveCommonMimeType(emptyList()))
        assertEquals("image/png", FileShareHelper.resolveCommonMimeType(listOf("a.png", "b.png")))
        assertEquals("image/*", FileShareHelper.resolveCommonMimeType(listOf("a.png", "b.jpg")))
        assertEquals("*/*", FileShareHelper.resolveCommonMimeType(listOf("a.png", "b.pdf")))
    }
}
