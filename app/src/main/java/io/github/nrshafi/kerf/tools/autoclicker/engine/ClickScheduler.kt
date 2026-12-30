package io.github.nrshafi.kerf.tools.autoclicker.engine

import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopCondition
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopReason
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow

data class SchedulerProgress(
    val completedCycles: Int,
    val activeStepId: String?,
    val elapsedMillis: Long,
    val remainingMillis: Long?,
)

/**
 * Pure-Kotlin cooperative Auto Clicker execution loop.
 * Awaits each dispatched gesture strictly before waiting delayAfterMs so gestures never overlap or queue stale clicks.
 */
class ClickScheduler(
    private val humanizer: Humanizer = Humanizer(),
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    suspend fun run(
        profile: ClickProfile,
        isPaused: MutableStateFlow<Boolean>,
        executeStep: suspend (ClickStep, Long) -> Boolean,
        delayFn: suspend (Long) -> Unit,
        onProgress: (SchedulerProgress) -> Unit = {},
    ): StopReason {
        val enabledSteps = profile.steps.filter { it.enabled }.sortedBy { it.order }
        if (enabledSteps.isEmpty()) return StopReason.NO_ENABLED_STEPS

        val startTime = nowMillis()
        var completedCycles = 0
        val maxCycles = (profile.stopCondition as? StopCondition.Cycles)?.count?.coerceAtLeast(1)
        val maxDurationMs = (profile.stopCondition as? StopCondition.Duration)?.durationMillis?.coerceAtLeast(1L)

        while (true) {
            currentCoroutineContext().ensureActive()
            while (isPaused.value) {
                currentCoroutineContext().ensureActive()
                delayFn(40L)
            }

            if (maxDurationMs != null && (nowMillis() - startTime) >= maxDurationMs) {
                return StopReason.DURATION_LIMIT_REACHED
            }
            if (maxCycles != null && completedCycles >= maxCycles) {
                return StopReason.CYCLE_LIMIT_REACHED
            }

            for (step in enabledSteps) {
                val repeats = step.repeatCount.coerceAtLeast(1)
                for (r in 0 until repeats) {
                    currentCoroutineContext().ensureActive()
                    while (isPaused.value) {
                        currentCoroutineContext().ensureActive()
                        delayFn(40L)
                    }
                    val elapsed = (nowMillis() - startTime).coerceAtLeast(0L)
                    if (maxDurationMs != null && elapsed >= maxDurationMs) {
                        return StopReason.DURATION_LIMIT_REACHED
                    }
                    val remaining = maxDurationMs?.let { (it - elapsed).coerceAtLeast(0L) }
                    onProgress(
                        SchedulerProgress(
                            completedCycles = completedCycles,
                            activeStepId = step.id,
                            elapsedMillis = elapsed,
                            remainingMillis = remaining,
                        ),
                    )

                    val delayMs = if (step.action is ClickAction.DelayOnly) {
                        humanizer.jitterDelayMs(step.action.waitMs, profile.humanization, profile.backend)
                    } else {
                        val dispatchedOk = executeStep(step, step.delayAfterMs)
                        if (!dispatchedOk) {
                            return StopReason.GESTURE_CANCELLED
                        }
                        humanizer.jitterDelayMs(step.delayAfterMs, profile.humanization, profile.backend)
                    }

                    currentCoroutineContext().ensureActive()
                    val boundedDelay = if (maxDurationMs != null) {
                        val rem = (maxDurationMs - (nowMillis() - startTime)).coerceAtLeast(0L)
                        if (rem == 0L) return StopReason.DURATION_LIMIT_REACHED
                        delayMs.coerceAtMost(rem)
                    } else {
                        delayMs
                    }
                    if (boundedDelay > 0L) {
                        delayFn(boundedDelay)
                    }
                }
            }

            completedCycles++
            val elapsedAfterCycle = (nowMillis() - startTime).coerceAtLeast(0L)
            onProgress(
                SchedulerProgress(
                    completedCycles = completedCycles,
                    activeStepId = null,
                    elapsedMillis = elapsedAfterCycle,
                    remainingMillis = maxDurationMs?.let { (it - elapsedAfterCycle).coerceAtLeast(0L) },
                ),
            )
            if (maxCycles != null && completedCycles >= maxCycles) {
                return StopReason.CYCLE_LIMIT_REACHED
            }
        }
    }
}
