package io.github.nrshafi.kerf.tools.autoclicker.engine

import io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileJson
import io.github.nrshafi.kerf.tools.autoclicker.domain.AutoClickerTemplates
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickMode
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoClickerUxMathTest {

    @Test
    fun unitConversionAndFormattingWorkCleanly() {
        assertEquals(IntervalUnit.MS, ClickRateMath.bestUnitFor(250L))
        assertEquals(IntervalUnit.SECONDS, ClickRateMath.bestUnitFor(1_500L))
        assertEquals(IntervalUnit.MINUTES, ClickRateMath.bestUnitFor(120_000L))

        assertEquals("250", ClickRateMath.toUnitInput(250L, IntervalUnit.MS))
        assertEquals("1.5", ClickRateMath.toUnitInput(1_500L, IntervalUnit.SECONDS))
        assertEquals("2", ClickRateMath.toUnitInput(120_000L, IntervalUnit.MINUTES))

        assertEquals(2_500L, ClickRateMath.fromUnitInput("2.5", IntervalUnit.SECONDS))
        assertEquals(90_000L, ClickRateMath.fromUnitInput("1,5", IntervalUnit.MINUTES))
        assertEquals(15L, ClickRateMath.fromUnitInput("5", IntervalUnit.MS))
        assertNull(ClickRateMath.fromUnitInput("abc", IntervalUnit.SECONDS))

        assertEquals("50 ms", ClickRateMath.formatDelayShort(50L))
        assertEquals("1.5 s", ClickRateMath.formatDelayShort(1_500L))
        assertEquals("2m", ClickRateMath.formatDelayShort(120_000L))
        assertEquals("1m 30s", ClickRateMath.formatDelayShort(90_000L))
    }

    @Test
    fun summarizeProfileComputesPaceAndSub50msWarning() {
        val fastProfile = ClickProfile(
            id = "fast",
            name = "Fast",
            steps = listOf(
                ClickStep(
                    id = "s1",
                    order = 0,
                    label = "Tap",
                    action = ClickAction.Tap(0.5f, 0.5f, pressDurationMs = 30L),
                    delayAfterMs = 20L,
                    repeatCount = 2,
                ),
            ),
        )
        val fastSummary = ClickRateMath.summarizeProfile(fastProfile)
        assertEquals(1, fastSummary.enabledSteps)
        assertEquals(2, fastSummary.actionsPerCycle)
        assertEquals(100L, fastSummary.estimatedCycleMs)
        assertEquals(20.0, fastSummary.actionsPerSecond, 0.01)
        assertTrue(fastSummary.hasSub50msWarning)

        val steadyProfile = fastProfile.copy(
            steps = fastProfile.steps.map { it.copy(delayAfterMs = 470L, repeatCount = 1) },
        )
        val steadySummary = ClickRateMath.summarizeProfile(steadyProfile)
        assertEquals(500L, steadySummary.estimatedCycleMs)
        assertEquals(2.0, steadySummary.actionsPerSecond, 0.01)
        assertFalse(steadySummary.hasSub50msWarning)
        assertEquals("~2/s • 500 ms/cycle", ClickRateMath.formatPaceBadge(steadySummary))
    }

    @Test
    fun canvasNormalizationSnapAndNudgeStayInSafeBounds() {
        assertEquals(ClickRateMath.MIN_NORM_BOUND, ClickRateMath.clampNormalized(-1f), 0.0001f)
        assertEquals(ClickRateMath.MAX_NORM_BOUND, ClickRateMath.clampNormalized(2f), 0.0001f)
        assertEquals(0.5f, ClickRateMath.clampNormalized(Float.NaN), 0.0001f)

        assertEquals(0.50f, ClickRateMath.snapNormalized(0.514f, snapEnabled = true, step = 0.05f), 0.001f)
        assertEquals(0.514f, ClickRateMath.snapNormalized(0.514f, snapEnabled = false, step = 0.05f), 0.001f)
        assertEquals(ClickRateMath.MAX_NORM_BOUND, ClickRateMath.nudgeNormalized(0.975f, 0.05f), 0.0001f)
    }

    @Test
    fun allSixTemplatesProduceValidUniqueProfiles() {
        assertEquals(6, AutoClickerTemplates.all.size)
        val ids = mutableSetOf<String>()
        for (tpl in AutoClickerTemplates.all) {
            val p1 = tpl.createProfile()
            val p2 = tpl.createProfile()
            assertTrue(p1.steps.isNotEmpty())
            assertNotEquals(p1.id, p2.id)
            assertTrue(ids.add(tpl.id))
            assertTrue(p1.steps.all { it.delayAfterMs >= 15L })
        }
    }

    @Test
    fun targetPackageNameRoundTripsAndDefaultsNullForLegacyJson() {
        val legacyJson = """
            {
              "id": "legacy-1",
              "name": "Legacy",
              "mode": "SINGLE_TARGET",
              "steps": [],
              "backend": "ACCESSIBILITY"
            }
        """.trimIndent()
        val decodedLegacy = ClickProfileJson.decodeProfile(legacyJson).getOrThrow()
        assertNull(decodedLegacy.targetPackageName)

        val modern = ClickProfile(
            id = "mod-1",
            name = "Reader",
            mode = ClickMode.SINGLE_TARGET,
            targetPackageName = "  com.example.reader  ",
        )
        val encoded = ClickProfileJson.encodeProfile(ClickProfileJson.normalizeProfile(modern))
        val decoded = ClickProfileJson.decodeProfile(encoded).getOrThrow()
        assertEquals("com.example.reader", decoded.targetPackageName)
    }
}
