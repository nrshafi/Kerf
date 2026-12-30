package io.github.nrshafi.kerf.tools.light.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoOffAndBatteryGuardTest {
    @Test
    fun autoOffTimerComputesExpiryAndFormatsCountdown() {
        val start = 1_000_000L
        val duration = AutoOffTimerEngine.durationMillisForMinutes(5)
        assertEquals(300_000L, duration)
        val deadline = start + duration

        assertFalse(AutoOffTimerEngine.isExpired(deadline, start + 299_000L))
        assertEquals(1L, AutoOffTimerEngine.remainingSeconds(deadline, start + 299_000L))
        assertTrue(AutoOffTimerEngine.isExpired(deadline, deadline))
        assertEquals(0L, AutoOffTimerEngine.remainingSeconds(deadline, deadline + 5_000L))

        assertEquals("00:05", AutoOffTimerEngine.formatCountdown(5L))
        assertEquals("05:00", AutoOffTimerEngine.formatCountdown(300L))
        assertEquals("1:02:03", AutoOffTimerEngine.formatCountdown(3_723L))
    }

    @Test
    fun batteryGuardRespectsThresholdAndChargingState() {
        assertFalse(BatteryGuardPolicy.shouldShutOff(batteryPercent = 4, isCharging = false, thresholdPercent = 0))
        assertFalse(BatteryGuardPolicy.shouldShutOff(batteryPercent = 4, isCharging = true, thresholdPercent = 10))
        assertTrue(BatteryGuardPolicy.shouldShutOff(batteryPercent = 10, isCharging = false, thresholdPercent = 10))
        assertTrue(BatteryGuardPolicy.shouldShutOff(batteryPercent = 5, isCharging = false, thresholdPercent = 10))
        assertFalse(BatteryGuardPolicy.shouldShutOff(batteryPercent = 11, isCharging = false, thresholdPercent = 10))
        assertFalse(BatteryGuardPolicy.shouldShutOff(batteryPercent = -1, isCharging = false, thresholdPercent = 10))
    }
}
