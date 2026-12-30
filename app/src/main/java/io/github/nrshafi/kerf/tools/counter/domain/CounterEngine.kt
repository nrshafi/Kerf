package io.github.nrshafi.kerf.tools.counter.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

object CounterEngine {
    const val MAX_EVENTS_PER_COUNTER = 1_000
    const val COLOR_TOKEN_COUNT = 6

    fun normalizeItem(item: CounterItem, nowMillis: Long): CounterItem {
        val safeStep = item.step.coerceAtLeast(1L)
        val safeQuickSteps = item.quickSteps
            .filter { it > 0L }
            .distinct()
            .take(6)
            .ifEmpty { listOf(1L, 5L, 10L) }
        val (safeMin, safeMax) = if (item.minValue != null && item.maxValue != null && item.minValue > item.maxValue) {
            item.maxValue to item.minValue
        } else {
            item.minValue to item.maxValue
        }
        val clampedDefault = clampToBounds(item.defaultValue, safeMin, safeMax)
        val clampedValue = clampToBounds(item.value, safeMin, safeMax)
        val safeGoal = item.goalValue?.takeIf { it > 0L }
        val safeMilestone = item.milestoneEvery?.takeIf { it > 0L }
        val safeCreated = if (item.createdEpochMillis > 0L) item.createdEpochMillis else nowMillis
        val safeLastReset = if (item.lastResetEpochMillis > 0L) item.lastResetEpochMillis else safeCreated
        val safeEvents = if (item.events.size > MAX_EVENTS_PER_COUNTER) {
            item.events.takeLast(MAX_EVENTS_PER_COUNTER)
        } else {
            item.events
        }
        return item.copy(
            name = item.name.trim().ifEmpty { "Counter" },
            value = clampedValue,
            defaultValue = clampedDefault,
            step = safeStep,
            quickSteps = safeQuickSteps,
            minValue = safeMin,
            maxValue = safeMax,
            goalValue = safeGoal,
            milestoneEvery = safeMilestone,
            tag = item.tag.trim(),
            colorTokenIndex = ((item.colorTokenIndex % COLOR_TOKEN_COUNT) + COLOR_TOKEN_COUNT) % COLOR_TOKEN_COUNT,
            createdEpochMillis = safeCreated,
            lastResetEpochMillis = safeLastReset,
            events = safeEvents,
        )
    }

    fun applyDelta(
        item: CounterItem,
        rawDelta: Long,
        nowMillis: Long,
    ): CounterMutationResult {
        if (item.locked) {
            return CounterMutationResult(
                item = item,
                appliedDelta = 0L,
                blockedByLock = true,
            )
        }
        if (rawDelta == 0L) {
            return CounterMutationResult(item = item, appliedDelta = 0L)
        }

        val oldValue = item.value
        val saturated = saturatingAdd(oldValue, rawDelta)
        val clamped = clampToBounds(saturated, item.minValue, item.maxValue)
        val wasClamped = clamped != saturated
        val appliedDelta = saturatingSubtract(clamped, oldValue)

        if (appliedDelta == 0L) {
            return CounterMutationResult(
                item = item,
                appliedDelta = 0L,
                clampedByBound = wasClamped,
            )
        }

        val eventType = if (appliedDelta > 0L) CounterEventType.INCREMENT else CounterEventType.DECREMENT
        val updatedEvents = appendEvent(
            existing = item.events,
            event = CounterEvent(
                timestampMillis = nowMillis,
                delta = appliedDelta,
                resultingValue = clamped,
                type = eventType,
            ),
        )
        val hitGoal = crossedGoal(oldValue, clamped, item.goalValue)
        val hitMilestone = crossedMilestone(oldValue, clamped, item.milestoneEvery)

        return CounterMutationResult(
            item = item.copy(value = clamped, events = updatedEvents),
            appliedDelta = appliedDelta,
            clampedByBound = wasClamped,
            hitGoal = hitGoal,
            hitMilestone = hitMilestone,
        )
    }

    fun setValue(
        item: CounterItem,
        targetValue: Long,
        nowMillis: Long,
    ): CounterMutationResult {
        if (item.locked) {
            return CounterMutationResult(
                item = item,
                appliedDelta = 0L,
                blockedByLock = true,
            )
        }
        val oldValue = item.value
        val clamped = clampToBounds(targetValue, item.minValue, item.maxValue)
        val wasClamped = clamped != targetValue
        val appliedDelta = saturatingSubtract(clamped, oldValue)

        val updatedEvents = appendEvent(
            existing = item.events,
            event = CounterEvent(
                timestampMillis = nowMillis,
                delta = appliedDelta,
                resultingValue = clamped,
                type = CounterEventType.SET,
            ),
        )
        return CounterMutationResult(
            item = item.copy(value = clamped, events = updatedEvents),
            appliedDelta = appliedDelta,
            clampedByBound = wasClamped,
            hitGoal = crossedGoal(oldValue, clamped, item.goalValue),
            hitMilestone = crossedMilestone(oldValue, clamped, item.milestoneEvery),
        )
    }

    fun resetCounter(
        item: CounterItem,
        nowMillis: Long,
        isAutoReset: Boolean = false,
    ): CounterItem {
        val target = clampToBounds(item.defaultValue, item.minValue, item.maxValue)
        val delta = saturatingSubtract(target, item.value)
        val eventType = if (isAutoReset) CounterEventType.AUTO_RESET else CounterEventType.RESET
        val updatedEvents = appendEvent(
            existing = item.events,
            event = CounterEvent(
                timestampMillis = nowMillis,
                delta = delta,
                resultingValue = target,
                type = eventType,
            ),
        )
        return item.copy(
            value = target,
            lastResetEpochMillis = nowMillis,
            events = updatedEvents,
        )
    }

    /**
     * Checks all counters lazily against local calendar boundaries without any background alarms.
     * Returns updated counters and the number of counters that auto-reset.
     */
    fun evaluateAutoResets(
        counters: List<CounterItem>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Pair<List<CounterItem>, Int> {
        var resetCount = 0
        val updated = counters.map { raw ->
            val anchorMillis = when {
                raw.lastResetEpochMillis > 0L -> raw.lastResetEpochMillis
                raw.createdEpochMillis > 0L -> raw.createdEpochMillis
                else -> nowMillis
            }
            val item = if (raw.lastResetEpochMillis <= 0L) {
                raw.copy(lastResetEpochMillis = anchorMillis)
            } else {
                raw
            }
            if (shouldAutoReset(item.autoReset, anchorMillis, nowMillis, zoneId)) {
                resetCount++
                resetCounter(item, nowMillis, isAutoReset = true)
            } else {
                item
            }
        }
        return updated to resetCount
    }

    fun shouldAutoReset(
        period: AutoResetPeriod,
        lastResetEpochMillis: Long,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (period == AutoResetPeriod.NONE) return false
        if (lastResetEpochMillis <= 0L || nowMillis <= lastResetEpochMillis) return false

        val lastDate = Instant.ofEpochMilli(lastResetEpochMillis).atZone(zoneId).toLocalDate()
        val currentDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()

        return when (period) {
            AutoResetPeriod.NONE -> false
            AutoResetPeriod.DAILY -> currentDate.isAfter(lastDate)
            AutoResetPeriod.WEEKLY -> {
                val lastMonday = lastDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                val currentMonday = currentDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                currentMonday.isAfter(lastMonday)
            }
            AutoResetPeriod.MONTHLY -> {
                YearMonth.from(currentDate).isAfter(YearMonth.from(lastDate))
            }
        }
    }

    fun clampToBounds(value: Long, minValue: Long?, maxValue: Long?): Long {
        var result = value
        if (minValue != null && result < minValue) result = minValue
        if (maxValue != null && result > maxValue) result = maxValue
        return result
    }

    fun goalProgressFraction(item: CounterItem): Float? {
        val goal = item.goalValue ?: return null
        if (goal <= 0L) return null
        val start = item.defaultValue
        val span = goal - start
        return if (span > 0L) {
            ((item.value - start).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        } else {
            (item.value.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
        }
    }

    fun nextMilestoneValue(item: CounterItem): Long? {
        val every = item.milestoneEvery ?: return null
        if (every <= 0L) return null
        val offset = item.value - item.defaultValue
        return if (offset < 0L) {
            item.defaultValue + every
        } else {
            val steps = (offset / every) + 1L
            saturatingAdd(item.defaultValue, saturatingMultiply(steps, every))
        }
    }

    private fun crossedGoal(oldValue: Long, newValue: Long, goalValue: Long?): Boolean {
        val goal = goalValue ?: return false
        return newValue > oldValue && oldValue < goal && newValue >= goal
    }

    private fun crossedMilestone(oldValue: Long, newValue: Long, milestoneEvery: Long?): Boolean {
        val every = milestoneEvery ?: return false
        if (every <= 0L || newValue <= oldValue) return false
        val prevBucket = Math.floorDiv(oldValue, every)
        val newBucket = Math.floorDiv(newValue, every)
        return newBucket > prevBucket
    }

    private fun appendEvent(existing: List<CounterEvent>, event: CounterEvent): List<CounterEvent> {
        val combined = ArrayList<CounterEvent>((existing.size + 1).coerceAtMost(MAX_EVENTS_PER_COUNTER + 1))
        val dropCount = (existing.size + 1 - MAX_EVENTS_PER_COUNTER).coerceAtLeast(0)
        for (i in dropCount until existing.size) {
            combined.add(existing[i])
        }
        combined.add(event)
        return combined
    }

    private fun saturatingAdd(a: Long, b: Long): Long {
        val sum = a + b
        return when {
            ((a xor sum) and (b xor sum)) < 0L -> if (b > 0L) Long.MAX_VALUE else Long.MIN_VALUE
            else -> sum
        }
    }

    private fun saturatingSubtract(a: Long, b: Long): Long {
        val diff = a - b
        return when {
            ((a xor b) and (a xor diff)) < 0L -> if (a >= b) Long.MAX_VALUE else Long.MIN_VALUE
            else -> diff
        }
    }

    private fun saturatingMultiply(a: Long, b: Long): Long {
        if (a == 0L || b == 0L) return 0L
        if (a > Long.MAX_VALUE / b) return Long.MAX_VALUE
        return a * b
    }
}
