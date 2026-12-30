package io.github.nrshafi.kerf.tools.counter.domain

import kotlinx.serialization.Serializable

@Serializable
enum class AutoResetPeriod(val label: String) {
    NONE("Never"),
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
}

@Serializable
enum class CounterEventType {
    INCREMENT,
    DECREMENT,
    SET,
    RESET,
    AUTO_RESET,
}

@Serializable
data class CounterEvent(
    val timestampMillis: Long,
    val delta: Long,
    val resultingValue: Long,
    val type: CounterEventType,
)

@Serializable
data class CounterItem(
    val id: String,
    val name: String,
    val value: Long = 0L,
    val defaultValue: Long = 0L,
    val step: Long = 1L,
    val quickSteps: List<Long> = listOf(1L, 5L, 10L),
    val minValue: Long? = null,
    val maxValue: Long? = null,
    val goalValue: Long? = null,
    val milestoneEvery: Long? = null,
    val tag: String = "",
    val colorTokenIndex: Int = 0,
    val locked: Boolean = false,
    val autoReset: AutoResetPeriod = AutoResetPeriod.NONE,
    val lastResetEpochMillis: Long = 0L,
    val createdEpochMillis: Long = 0L,
    val sortOrder: Int = 0,
    val events: List<CounterEvent> = emptyList(),
)

@Serializable
data class CounterStorePayload(
    val schemaVersion: Int = 1,
    val counters: List<CounterItem> = emptyList(),
    val volumeKeysEnabled: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val keepScreenOn: Boolean = false,
    val boardTwoColumns: Boolean = true,
)

data class CounterMutationResult(
    val item: CounterItem,
    val appliedDelta: Long,
    val blockedByLock: Boolean = false,
    val clampedByBound: Boolean = false,
    val hitGoal: Boolean = false,
    val hitMilestone: Boolean = false,
)
