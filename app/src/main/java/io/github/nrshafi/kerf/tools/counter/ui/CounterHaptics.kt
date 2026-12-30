package io.github.nrshafi.kerf.tools.counter.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

class CounterHaptics(context: Context) {
    private val vibrator: Vibrator? = resolveVibrator(context.applicationContext)

    fun performStep() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        try {
            v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
        } catch (_: SecurityException) {
            // Ignore if OEM blocks vibration.
        } catch (_: IllegalArgumentException) {
            v.vibrate(VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    fun performMilestoneDoublePulse() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        try {
            val timings = longArrayOf(0L, 45L, 65L, 70L)
            val amplitudes = intArrayOf(0, 180, 0, 255)
            v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        } catch (_: SecurityException) {
            // Ignore if OEM blocks vibration.
        }
    }

    private fun resolveVibrator(appContext: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Vibrator::class.java)
        }
    }
}
