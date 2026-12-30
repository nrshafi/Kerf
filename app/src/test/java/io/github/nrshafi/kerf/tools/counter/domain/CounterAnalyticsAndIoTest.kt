package io.github.nrshafi.kerf.tools.counter.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class CounterAnalyticsAndIoTest {
    private val utc = ZoneOffset.UTC

    @Test
    fun computesPeriodDeltasAllTimeBoundsAndStreak() {
        val day0 = ZonedDateTime.of(2026, 6, 10, 12, 0, 0, 0, utc).toInstant().toEpochMilli()
        val day1 = ZonedDateTime.of(2026, 6, 9, 12, 0, 0, 0, utc).toInstant().toEpochMilli()
        val day2 = ZonedDateTime.of(2026, 6, 8, 12, 0, 0, 0, utc).toInstant().toEpochMilli()
        val day10 = ZonedDateTime.of(2026, 5, 31, 12, 0, 0, 0, utc).toInstant().toEpochMilli()

        val item = CounterItem(
            id = "stats1",
            name = "Pushups",
            value = 15L,
            defaultValue = 0L,
            events = listOf(
                CounterEvent(day10, delta = 20L, resultingValue = 20L, type = CounterEventType.INCREMENT),
                CounterEvent(day10 + 60_000L, delta = -20L, resultingValue = 0L, type = CounterEventType.AUTO_RESET),
                CounterEvent(day2, delta = 10L, resultingValue = 10L, type = CounterEventType.INCREMENT),
                CounterEvent(day1, delta = 12L, resultingValue = 22L, type = CounterEventType.INCREMENT),
                CounterEvent(day1 + 30_000L, delta = -2L, resultingValue = 20L, type = CounterEventType.DECREMENT),
                CounterEvent(day0, delta = 5L, resultingValue = 25L, type = CounterEventType.INCREMENT),
                CounterEvent(day0 + 10_000L, delta = -10L, resultingValue = 15L, type = CounterEventType.SET),
            ),
        )
        val stats = CounterAnalytics.compute(item, nowMillis = day0 + 60_000L, zoneId = utc)
        assertEquals(-5L, stats.todayDelta)
        assertEquals(10L, stats.yesterdayDelta)
        assertEquals(15L, stats.last7DaysDelta)
        assertEquals(35L, stats.last30DaysDelta)
        assertEquals(25L, stats.allTimeMax)
        assertEquals(0L, stats.allTimeMin)
        assertEquals(3, stats.currentDailyStreak)
        assertEquals(7, stats.buckets7Days.size)
        assertEquals(30, stats.buckets30Days.size)
    }

    @Test
    fun jsonRoundTripAndMergeReplaceModesWork() {
        val original = CounterStorePayload(
            schemaVersion = 1,
            counters = listOf(
                CounterItem(
                    id = "a",
                    name = "Water",
                    value = 4L,
                    step = 1L,
                    quickSteps = listOf(1L, 2L, 33L),
                    goalValue = 8L,
                    milestoneEvery = 4L,
                    tag = "Health",
                    autoReset = AutoResetPeriod.DAILY,
                    events = listOf(CounterEvent(1000L, 4L, 4L, CounterEventType.INCREMENT)),
                ),
            ),
            volumeKeysEnabled = true,
            hapticsEnabled = false,
        )
        val encoded = CounterImportExport.exportJson(original)
        val decoded = CounterImportExport.importJson(encoded, nowMillis = 5_000L).getOrThrow()
        assertEquals(original.volumeKeysEnabled, decoded.volumeKeysEnabled)
        assertEquals(original.hapticsEnabled, decoded.hapticsEnabled)
        assertEquals(1, decoded.counters.size)
        assertEquals(listOf(1L, 2L, 33L), decoded.counters.first().quickSteps)

        val merged = CounterImportExport.applyImport(original.counters, decoded.counters, CounterImportMode.MERGE, 6_000L)
        assertEquals(2, merged.size)
        assertTrue(merged[0].id != merged[1].id)

        val replaced = CounterImportExport.applyImport(original.counters, decoded.counters, CounterImportMode.REPLACE, 6_000L)
        assertEquals(1, replaced.size)
    }

    @Test
    fun csvExportsAndImportsBothKerfAndGentlecatFormats() {
        val items = listOf(
            CounterItem(id = "1", name = "Coffee, \"Espresso\"", value = 3L, step = 1L, goalValue = 5L, tag = "Habits"),
            CounterItem(id = "2", name = "Tasbih", value = 33L, step = 1L, goalValue = 99L, tag = "Daily"),
        )
        val csv = CounterImportExport.exportCsv(items)
        val parsedKerf = CounterImportExport.importCsv(csv, nowMillis = 10_000L).getOrThrow()
        assertEquals(0, parsedKerf.skippedRows)
        assertEquals(2, parsedKerf.counters.size)
        assertEquals("Coffee, \"Espresso\"", parsedKerf.counters[0].name)
        assertEquals(3L, parsedKerf.counters[0].value)
        assertEquals(5L, parsedKerf.counters[0].goalValue)
        assertEquals("Habits", parsedKerf.counters[0].tag)

        // gentlecat/counter style: BOM + no header or 2-column quoted rows
        val gentlecat = "\uFEFF\"Lap Count\",14\r\nBadRow\r\nWater,6\r\n"
        val parsedLegacy = CounterImportExport.importCsv(gentlecat, nowMillis = 20_000L).getOrThrow()
        assertEquals(1, parsedLegacy.skippedRows)
        assertEquals(2, parsedLegacy.counters.size)
        assertEquals("Lap Count", parsedLegacy.counters[0].name)
        assertEquals(14L, parsedLegacy.counters[0].value)
        assertEquals(1L, parsedLegacy.counters[0].step)
        assertEquals("Water", parsedLegacy.counters[1].name)
        assertEquals(6L, parsedLegacy.counters[1].value)
    }
}
