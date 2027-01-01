package io.github.nrshafi.kerf.tools.autoclicker.engine

import io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileJson
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickBackend
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickMode
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import io.github.nrshafi.kerf.tools.autoclicker.domain.GlobalNavAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.HumanizationConfig
import io.github.nrshafi.kerf.tools.autoclicker.domain.NormalizedPoint
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopCondition
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopReason
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ClickSchedulerTest {
    @Test
    fun respectsCyclesRepeatCountAndDisabledStepSkipping() = runTest {
        val profile = ClickProfile(
            id = "p1",
            name = "Test",
            mode = ClickMode.MULTI_SEQUENCE,
            stopCondition = StopCondition.Cycles(2),
            steps = listOf(
                ClickStep("a", 0, "Tap A", ClickAction.Tap(0.5f, 0.5f), delayAfterMs = 30L, repeatCount = 2, enabled = true),
                ClickStep("b", 1, "Skip B", ClickAction.Tap(0.1f, 0.1f), delayAfterMs = 30L, repeatCount = 1, enabled = false),
                ClickStep("c", 2, "Wait", ClickAction.DelayOnly(50L), delayAfterMs = 30L, repeatCount = 1, enabled = true),
            ),
        )
        val executed = mutableListOf<String>()
        val reason = ClickScheduler(Humanizer(Random(1))).run(
            profile = profile,
            isPaused = MutableStateFlow(false),
            executeStep = { step, _ ->
                executed.add(step.id)
                true
            },
            delayFn = { _ -> },
        )
        assertEquals(StopReason.CYCLE_LIMIT_REACHED, reason)
        assertEquals(listOf("a", "a", "a", "a"), executed)
    }

    @Test
    fun stopsAtDurationLimitUsingInjectableClock() = runTest {
        var fakeClock = 0L
        val profile = ClickProfile(
            id = "p2",
            name = "Timed",
            stopCondition = StopCondition.Duration(250L),
            steps = listOf(
                ClickStep("t", 0, "Tap", ClickAction.Tap(0.5f, 0.5f), delayAfterMs = 100L),
            ),
        )
        var count = 0
        val reason = ClickScheduler(
            humanizer = Humanizer(Random(1)),
            nowMillis = { fakeClock },
        ).run(
            profile = profile,
            isPaused = MutableStateFlow(false),
            executeStep = { _, _ ->
                count++
                true
            },
            delayFn = { ms -> fakeClock += ms },
        )
        assertEquals(StopReason.DURATION_LIMIT_REACHED, reason)
        assertEquals(3, count) // 0ms, 100ms, 200ms -> clamped delay 50ms -> 250ms stop
    }

    @Test
    fun supportsPauseResumeAndCooperativeCancellation() = runTest {
        val paused = MutableStateFlow(true)
        val profile = ClickProfile(
            id = "p3",
            name = "Cancelable",
            stopCondition = StopCondition.Infinite,
            steps = listOf(ClickStep("t", 0, "Tap", ClickAction.Tap(0.5f, 0.5f), delayAfterMs = 25L)),
        )
        var ticks = 0
        val job = launch {
            ClickScheduler().run(
                profile = profile,
                isPaused = paused,
                executeStep = { _, _ ->
                    ticks++
                    if (ticks >= 2) paused.value = true
                    true
                },
                delayFn = { _ -> kotlinx.coroutines.yield() },
            )
        }
        // Let pause spin safely, then resume briefly and cancel.
        paused.value = false
        while (ticks < 2) {
            kotlinx.coroutines.yield()
        }
        job.cancelAndJoin()
        assertTrue(ticks >= 2)
    }

    @Test
    fun clickProfileJsonRoundTripsAllActionTypes() {
        val profile = ClickProfile(
            id = "rt-1",
            name = "Full suite",
            mode = ClickMode.MULTI_SEQUENCE,
            backend = ClickBackend.SHIZUKU,
            stopCondition = StopCondition.Cycles(5),
            humanization = HumanizationConfig(delayJitterPercent = 15, positionScatterPx = 10, durationVarianceMs = 20),
            steps = listOf(
                ClickStep("1", 0, "Tap", ClickAction.Tap(0.2f, 0.3f, 40L)),
                ClickStep("2", 1, "Hold", ClickAction.Hold(0.4f, 0.5f, 650L)),
                ClickStep("3", 2, "Swipe", ClickAction.Swipe(0.1f, 0.8f, 0.9f, 0.2f, 300L)),
                ClickStep("4", 3, "Multi", ClickAction.MultiTap(listOf(NormalizedPoint(0.2f, 0.5f), NormalizedPoint(0.8f, 0.5f)))),
                ClickStep("5", 4, "Back", ClickAction.GlobalAction(GlobalNavAction.BACK)),
                ClickStep("6", 5, "Wait", ClickAction.DelayOnly(400L)),
            ),
        )
        val encoded = ClickProfileJson.encodeProfile(profile)
        val decoded = ClickProfileJson.decodeProfile(encoded).getOrThrow()
        assertEquals(profile, decoded)
    }

    @Test
    fun legacyAccessibilityBackendMigratesToShizuku() {
        val legacyJson = """
            {
              "id": "legacy-1",
              "name": "Old profile",
              "backend": "ACCESSIBILITY",
              "steps": [
                {
                  "id": "s1",
                  "order": 0,
                  "label": "Tap 1",
                  "action": {
                    "type": "io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction.Tap",
                    "xNorm": 0.5,
                    "yNorm": 0.5
                  }
                }
              ]
            }
        """.trimIndent()
        val decoded = ClickProfileJson.decodeProfile(legacyJson).getOrThrow()
        assertEquals(ClickBackend.SHIZUKU, decoded.backend)
        assertEquals(3, decoded.startDelaySeconds)
    }
}
