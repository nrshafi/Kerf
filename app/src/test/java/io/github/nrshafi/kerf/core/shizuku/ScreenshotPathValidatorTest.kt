package io.github.nrshafi.kerf.core.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenshotPathValidatorTest {

    private val appId = "io.github.nrshafi.kerf"

    @Test
    fun acceptsExactBackdropCachePath() {
        val expected = ScreenshotPathValidator.expectedBackdropPath(appId)
        assertEquals(
            "/storage/emulated/0/Android/data/io.github.nrshafi.kerf/cache/autoclicker_backdrop.png",
            expected,
        )
        assertTrue(ScreenshotPathValidator.isAllowedBackdropPath(expected, appId))
    }

    @Test
    fun rejectsTraversalWrongDirWrongFileAndInvalidAppId() {
        assertFalse(
            ScreenshotPathValidator.isAllowedBackdropPath(
                "/storage/emulated/0/Android/data/$appId/cache/../files/autoclicker_backdrop.png",
                appId,
            ),
        )
        assertFalse(
            ScreenshotPathValidator.isAllowedBackdropPath(
                "/storage/emulated/0/Android/data/$appId/cache/other.png",
                appId,
            ),
        )
        assertFalse(
            ScreenshotPathValidator.isAllowedBackdropPath(
                "/storage/emulated/0/Android/data/com.other.app/cache/autoclicker_backdrop.png",
                appId,
            ),
        )
        assertFalse(
            ScreenshotPathValidator.isAllowedBackdropPath(
                "/storage/emulated/0/Pictures/autoclicker_backdrop.png",
                appId,
            ),
        )
        assertFalse(ScreenshotPathValidator.isAllowedBackdropPath("", appId))
        assertFalse(
            ScreenshotPathValidator.isAllowedBackdropPath(
                "/storage/emulated/0/Android/data/$appId/cache/autoclicker_backdrop.png\u0000.txt",
                appId,
            ),
        )
        assertFalse(
            ScreenshotPathValidator.isAllowedBackdropPath(
                ScreenshotPathValidator.expectedBackdropPath("../evil"),
                "../evil",
            ),
        )
    }
}
