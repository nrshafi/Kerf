package io.github.nrshafi.kerf.tools.light.engine

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalPatternEngineTest {
    @Test
    fun strobeBpmHzAndDutyCycleMathIsAccurate() {
        val period120Bpm = SignalPatternEngine.bpmToPeriodMs(120)
        assertEquals(500L, period120Bpm)
        val timingLow = SignalPatternEngine.computeStrobeTiming(period120Bpm, dutyCyclePercent = 20)
        assertEquals(100L, timingLow.onMs)
        assertEquals(400L, timingLow.offMs)
        assertEquals(2.0f, timingLow.frequencyHz, 0.01f)
        assertFalse(timingLow.requiresPhotosensitiveWarning)

        val period10Hz = SignalPatternEngine.hzToPeriodMs(10f)
        assertEquals(100L, period10Hz)
        val timingHigh = SignalPatternEngine.computeStrobeTiming(period10Hz, dutyCyclePercent = 70)
        assertEquals(70L, timingHigh.onMs)
        assertEquals(30L, timingHigh.offMs)
        assertTrue(timingHigh.requiresPhotosensitiveWarning)
    }

    @Test
    fun ituMorseEncodesSosAndWordsWithExactUnitRatios() {
        val sos = SignalPatternEngine.encodeSos(wpm = 12) // dot = 100ms
        assertEquals("SOS", sos.normalizedText)
        assertEquals("... --- ...", sos.timeline)
        val unit = SignalPatternEngine.dotDurationMs(12)
        assertEquals(100L, unit)

        // First S: dot(1), gap(1), dot(1), gap(1), dot(1)
        assertEquals(true, sos.steps[0].on)
        assertEquals(100L, sos.steps[0].durationMs)
        assertEquals(false, sos.steps[1].on)
        assertEquals(100L, sos.steps[1].durationMs)
        // Letter gap between S and O: 3u = 300ms
        assertEquals(false, sos.steps[5].on)
        assertEquals(300L, sos.steps[5].durationMs)
        // O dash: 3u = 300ms
        assertEquals(true, sos.steps[6].on)
        assertEquals(300L, sos.steps[6].durationMs)

        val phrase = SignalPatternEngine.encodeMorse("HI 5!", wpm = 20) // unit = 60ms
        assertEquals("HI 5!", phrase.normalizedText)
        assertTrue(phrase.timeline.contains(" / "))
        assertTrue(phrase.steps.any { !it.on && it.durationMs == 60L * 7L })
    }

    @Test
    fun runMorseSequenceEmitsExpectedStatesAndTurnsOffAtEnd() = runTest {
        val encoded = SignalPatternEngine.encodeMorse("E T", wpm = 20)
        val log = mutableListOf<Pair<Boolean, Long>>()
        SignalPatternEngine.runMorseSequence(
            encoded = encoded,
            loop = false,
            interLoopGapMs = 600L,
            onState = { on, _ -> log.add(on to (if (log.isEmpty()) 0L else 1L)) },
            delayFn = { _ -> },
        )
        // E(on), wordGap(off), T(on), finally(off)
        assertEquals(listOf(true, false, true, false), log.map { it.first })
    }
}
