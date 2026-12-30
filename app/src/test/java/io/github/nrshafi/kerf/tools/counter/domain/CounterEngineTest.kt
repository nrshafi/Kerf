package io.github.nrshafi.kerf.tools.counter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class CounterEngineTest {
    private val utc = ZoneOffset.UTC

    @Test
    fun applyDeltaClampsBoundsAndDetectsGoalsAndMilestones() {
        val base = CounterItem(
            id = "c1",
            name = "Dhikr",
            value = 30L,
            defaultValue = 0L,
            step = 5L,
            minValue = 0L,
            maxValue = 100L,
            goalValue = 35L,
            milestoneEvery = 33L,
            createdEpochMillis = 1_000L,
            lastResetEpochMillis = 1_000L,
        )
        val r1 = CounterEngine.applyDelta(base, 5L, nowMillis = 2_000L)
        assertEquals(35L, r1.item.value)
        assertEquals(5L, r1.appliedDelta)
        assertTrue(r1.hitGoal)
        assertTrue(r1.hitMilestone)
        assertFalse(r1.clampedByBound)
        assertEquals(CounterEventType.INCREMENT, r1.item.events.last().type)

        // Clamped by max
        val rMax = CounterEngine.applyDelta(r1.item, 90L, nowMillis = 3_000L)
        assertEquals(100L, rMax.item.value)
        assertEquals(65L, rMax.appliedDelta)
        assertTrue(rMax.clampedByBound)

        // Clamped at min
        val rMin = CounterEngine.applyDelta(rMax.item, -200L, nowMillis = 4_000L)
        assertEquals(0L, rMin.item.value)
        assertEquals(-100L, rMin.appliedDelta)
        assertTrue(rMin.clampedByBound)
        assertEquals(CounterEventType.DECREMENT, rMin.item.events.last().type)
    }

    @Test
    fun lockedCounterBlocksDeltaAndSet() {
        val locked = CounterItem(id = "lock1", name = "Locked", value = 10L, locked = true)
        val d = CounterEngine.applyDelta(locked, 1L, 1_000L)
        assertTrue(d.blockedByLock)
        assertEquals(10L, d.item.value)
        assertTrue(d.item.events.isEmpty())

        val s = CounterEngine.setValue(locked, 42L, 2_000L)
        assertTrue(s.blockedByLock)
        assertEquals(10L, s.item.value)
    }

    @Test
    fun eventLogCapsAtOneThousandEntries() {
        var item = CounterItem(id = "cap", name = "Cap", value = 0L, createdEpochMillis = 1L, lastResetEpochMillis = 1L)
        for (i in 1..1_050) {
            item = CounterEngine.applyDelta(item, 1L, nowMillis = i.toLong()).item
        }
        assertEquals(1_050L, item.value)
        assertEquals(CounterEngine.MAX_EVENTS_PER_COUNTER, item.events.size)
        assertEquals(51L, item.events.first().resultingValue)
        assertEquals(1_050L, item.events.last().resultingValue)
    }

    @Test
    fun lazyAutoResetEvaluatesDailyWeeklyAndMonthlyBoundaries() {
        // Sunday 2026-03-01 23:55 UTC
        val sundayLate = ZonedDateTime.of(2026, 3, 1, 23, 55, 0, 0, utc).toInstant().toEpochMilli()
        // Monday 2026-03-02 00:05 UTC (crosses daily & weekly Monday boundary, not monthly)
        val mondayEarly = ZonedDateTime.of(2026, 3, 2, 0, 5, 0, 0, utc).toInstant().toEpochMilli()
        // Wednesday 2026-04-01 00:05 UTC (crosses monthly boundary)
        val aprilFirst = ZonedDateTime.of(2026, 4, 1, 0, 5, 0, 0, utc).toInstant().toEpochMilli()

        val daily = CounterItem(
            id = "d",
            name = "Daily",
            value = 8L,
            defaultValue = 0L,
            autoReset = AutoResetPeriod.DAILY,
            lastResetEpochMillis = sundayLate,
            createdEpochMillis = sundayLate,
        )
        val weekly = CounterItem(
            id = "w",
            name = "Weekly",
            value = 12L,
            defaultValue = 2L,
            autoReset = AutoResetPeriod.WEEKLY,
            lastResetEpochMillis = sundayLate,
            createdEpochMillis = sundayLate,
        )
        val monthly = CounterItem(
            id = "m",
            name = "Monthly",
            value = 50L,
            defaultValue = 0L,
            autoReset = AutoResetPeriod.MONTHLY,
            lastResetEpochMillis = sundayLate,
            createdEpochMillis = sundayLate,
        )
        val none = CounterItem(
            id = "n",
            name = "None",
            value = 5L,
            autoReset = AutoResetPeriod.NONE,
            lastResetEpochMillis = sundayLate,
            createdEpochMillis = sundayLate,
        )

        val (afterMonday, countMonday) = CounterEngine.evaluateAutoResets(
            counters = listOf(daily, weekly, monthly, none),
            nowMillis = mondayEarly,
            zoneId = utc,
        )
        assertEquals(2, countMonday)
        assertEquals(0L, afterMonday[0].value)
        assertEquals(CounterEventType.AUTO_RESET, afterMonday[0].events.last().type)
        assertEquals(-8L, afterMonday[0].events.last().delta)
        assertEquals(2L, afterMonday[1].value)
        assertEquals(50L, afterMonday[2].value)
        assertEquals(5L, afterMonday[3].value)

        val (afterApril, countApril) = CounterEngine.evaluateAutoResets(
            counters = afterMonday,
            nowMillis = aprilFirst,
            zoneId = utc,
        )
        assertEquals(3, countApril)
        assertEquals(0L, afterApril[2].value)
        assertEquals(-50L, afterApril[2].events.last().delta)
        assertEquals(5L, afterApril[3].value)
    }

    @Test
    fun saturatingDeltaPreventsLongOverflow() {
        val high = CounterItem(id = "ovf", name = "Max", value = Long.MAX_VALUE - 2L)
        val res = CounterEngine.applyDelta(high, 10L, 1_000L)
        assertEquals(Long.MAX_VALUE, res.item.value)
        assertEquals(2L, res.appliedDelta)
    }
}
