package io.github.nrshafi.kerf.tools.framegrab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoFrameTimeMathTest {
    @Test
    fun clampsStepsAndFormatsTimestamps() {
        assertEquals(0L, VideoFrameTimeMath.clampTimestampMs(-500L, 10_000L))
        assertEquals(10_000L, VideoFrameTimeMath.clampTimestampMs(25_000L, 10_000L))
        assertEquals(9_500L, VideoFrameTimeMath.stepTimestampMs(9_000L, 500L, 10_000L))
        assertEquals(0L, VideoFrameTimeMath.stepTimestampMs(200L, -1_000L, 10_000L))

        assertEquals("00:05.250", VideoFrameTimeMath.formatTimestamp(5_250L))
        assertEquals("01:02:03.004", VideoFrameTimeMath.formatTimestamp(3_723_004L))
    }

    @Test
    fun parsesTimestampsAndBuildsSafeFileNames() {
        assertEquals(12_500L, VideoFrameTimeMath.parseTimestampToMs("12.5"))
        assertEquals(65_200L, VideoFrameTimeMath.parseTimestampToMs("01:05.200"))
        assertEquals(3_723_004L, VideoFrameTimeMath.parseTimestampToMs("01:02:03.004"))
        assertNull(VideoFrameTimeMath.parseTimestampToMs("01:75"))
        assertNull(VideoFrameTimeMath.parseTimestampToMs("bad"))

        assertEquals(
            "my_clip_2026_frame_01m_05s_250ms.png",
            VideoFrameTimeMath.buildOutputFileName("my clip:2026.mp4", 65_250L),
        )
    }
}
