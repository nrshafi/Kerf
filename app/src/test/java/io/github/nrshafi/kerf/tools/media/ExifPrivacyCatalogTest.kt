package io.github.nrshafi.kerf.tools.media

import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExifPrivacyCatalogTest {
    @Test
    fun coversSensitiveTagsAndPreservesOrientation() {
        val tags = ExifPrivacyCatalog.allScrubbedTags
        assertTrue(ExifInterface.TAG_GPS_LATITUDE in tags)
        assertTrue(ExifInterface.TAG_GPS_LONGITUDE in tags)
        assertTrue(ExifInterface.TAG_MAKE in tags)
        assertTrue(ExifInterface.TAG_MODEL in tags)
        assertTrue(ExifInterface.TAG_DATETIME_ORIGINAL in tags)
        assertTrue(ExifInterface.TAG_OFFSET_TIME_ORIGINAL in tags)
        assertTrue(ExifInterface.TAG_XMP in tags)
        assertTrue(ExifInterface.TAG_THUMBNAIL_IMAGE_WIDTH in tags)
        assertTrue(ExifInterface.TAG_THUMBNAIL_IMAGE_LENGTH in tags)
        assertTrue(ExifInterface.TAG_ORF_THUMBNAIL_IMAGE in tags)
        assertFalse(ExifInterface.TAG_ORIENTATION in tags)
    }
}
