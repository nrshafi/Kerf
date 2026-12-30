package io.github.nrshafi.kerf.tools.counter.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class DailyBucket(
    val date: LocalDate,
    val netDelta: Long,
    val positiveAdds: Long,
    val eventCount: Int,
)

data class CounterStats(
    val todayDelta: Long,
    val yesterdayDelta: Long,
    val last7DaysDelta: Long,
    val last30DaysDelta: Long,
    val allTimeMax: Long,
    val allTimeMin: Long,
    val currentDailyStreak: Int,
    val buckets7Days: List<DailyBucket>,
    val buckets30Days: List<DailyBucket>,
)

object CounterAnalytics {
    fun compute(
        item: CounterItem,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CounterStats {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val yesterday = today.minusDays(1)
        val start7 = today.minusDays(6)
        val start30 = today.minusDays(29)

        val dayMap = mutableMapOf<LocalDate, MutableDayAcc>()
        var allTimeMax = item.value
        var allTimeMin = item.value
        val activeDates = mutableSetOf<LocalDate>()

        item.events.forEach { event ->
            val preValue = event.resultingValue - event.delta
            if (event.resultingValue > allTimeMax) allTimeMax = event.resultingValue
            if (event.resultingValue < allTimeMin) allTimeMin = event.resultingValue
            if (preValue > allTimeMax) allTimeMax = preValue
            if (preValue < allTimeMin) allTimeMin = preValue

            val isActivity = event.type == CounterEventType.INCREMENT ||
                event.type == CounterEventType.DECREMENT ||
                event.type == CounterEventType.SET
            if (isActivity) {
                val eventDate = Instant.ofEpochMilli(event.timestampMillis).atZone(zoneId).toLocalDate()
                val acc = dayMap.getOrPut(eventDate) { MutableDayAcc() }
                acc.netDelta += event.delta
                if (event.delta > 0L) {
                    acc.positiveAdds += event.delta
                }
                acc.eventCount++
                if (event.delta != 0L) {
                    activeDates.add(eventDate)
                }
            }
        }

        val buckets30 = (29 downTo 0).map { daysAgo ->
            val date = today.minusDays(daysAgo.toLong())
            val acc = dayMap[date]
            DailyBucket(
                date = date,
                netDelta = acc?.netDelta ?: 0L,
                positiveAdds = acc?.positiveAdds ?: 0L,
                eventCount = acc?.eventCount ?: 0,
            )
        }
        val buckets7 = buckets30.takeLast(7)

        val todayDelta = dayMap[today]?.netDelta ?: 0L
        val yesterdayDelta = dayMap[yesterday]?.netDelta ?: 0L
        val last7DaysDelta = buckets7.sumOf { it.netDelta }
        val last30DaysDelta = buckets30.sumOf { it.netDelta }
        val streak = computeStreak(activeDates = activeDates, today = today, yesterday = yesterday)

        // Suppress unused-var notice cleanly if refactoring later; kept readable via bounds.
        check(start7 >= start30)
        return CounterStats(
            todayDelta = todayDelta,
            yesterdayDelta = yesterdayDelta,
            last7DaysDelta = last7DaysDelta,
            last30DaysDelta = last30DaysDelta,
            allTimeMax = allTimeMax,
            allTimeMin = allTimeMin,
            currentDailyStreak = streak,
            buckets7Days = buckets7,
            buckets30Days = buckets30,
        )
    }

    private fun computeStreak(
        activeDates: Set<LocalDate>,
        today: LocalDate,
        yesterday: LocalDate,
    ): Int {
        var cursor = when {
            today in activeDates -> today
            yesterday in activeDates -> yesterday
            else -> return 0
        }
        var streak = 0
        while (cursor in activeDates) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private class MutableDayAcc(
        var netDelta: Long = 0L,
        var positiveAdds: Long = 0L,
        var eventCount: Int = 0,
    )
}
