package io.github.nrshafi.kerf.tools.light.ui

import android.app.Application
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.nrshafi.kerf.core.storage.AppPreferencesRepository
import io.github.nrshafi.kerf.tools.light.engine.AutoOffTimerEngine
import io.github.nrshafi.kerf.tools.light.engine.BatteryGuardPolicy
import io.github.nrshafi.kerf.tools.light.engine.KelvinColorMath
import io.github.nrshafi.kerf.tools.light.engine.SignalPatternEngine
import io.github.nrshafi.kerf.tools.light.engine.TorchController
import io.github.nrshafi.kerf.tools.light.engine.TorchState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LightMode(val label: String) {
    BACK_LED("Back LED"),
    SCREEN("Screen"),
    SIGNAL("Signal"),
    DUAL("Dual"),
}

enum class ScreenAmbientMode(val label: String) {
    STEADY("Steady"),
    CANDLE("Candle"),
    BEACON("Beacon"),
}

enum class SignalKind(val label: String) {
    NONE("Off"),
    STROBE("Strobe"),
    MORSE("Morse"),
    BEACON("Soft beacon"),
}

data class ScreenLightPreset(
    val label: String,
    val argb: Int,
    val kelvin: Int? = null,
)

val DEFAULT_SCREEN_PRESETS: List<ScreenLightPreset> = listOf(
    ScreenLightPreset("Pure White", 0xFFFFFFFF.toInt(), 6500),
    ScreenLightPreset("Warm 2700K", KelvinColorMath.kelvinToRgbInt(2700), 2700),
    ScreenLightPreset("Red Night", 0xFFFF1E1E.toInt(), null),
    ScreenLightPreset("Soft Amber", 0xFFFFB74D.toInt(), 2100),
    ScreenLightPreset("Green", 0xFF2EE068.toInt(), null),
    ScreenLightPreset("Blue", 0xFF3B82F6.toInt(), null),
)

data class LightUiState(
    val mode: LightMode = LightMode.BACK_LED,
    val torch: TorchState = TorchState(),
    val screenColorArgb: Int = 0xFFFFFFFF.toInt(),
    val screenKelvin: Int = 4500,
    val screenBrightness: Float = 0.85f,
    val screenAmbientMode: ScreenAmbientMode = ScreenAmbientMode.STEADY,
    val screenFullScreenOpen: Boolean = false,
    val screenDisplayOnFactor: Float = 1f,
    val favoriteSwatches: List<String> = emptyList(),
    val strobeBpm: Int = 120,
    val strobeHz: Float = 2.0f,
    val strobeDutyPercent: Int = 50,
    val morseText: String = "SOS",
    val morseWpm: Int = 12,
    val morseLoop: Boolean = true,
    val morseTimeline: String = "... --- ...",
    val activeMorseSymbolIndex: Int = -1,
    val routeLed: Boolean = true,
    val routeScreen: Boolean = false,
    val routeHaptic: Boolean = false,
    val activeSignal: SignalKind = SignalKind.NONE,
    val signalFlashOn: Boolean = false,
    val photosensitiveWarningAccepted: Boolean = false,
    val showPhotosensitiveDialog: Boolean = false,
    val autoOffMinutes: Int = 0,
    val autoOffRemainingSeconds: Long = 0L,
    val batteryGuardPercent: Int = 0,
    val statusMessage: String? = null,
)

class LightViewModel(
    private val application: Application,
    private val torchController: TorchController,
    private val preferencesRepository: AppPreferencesRepository,
    initialFullScreen: Boolean = false,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LightUiState(
            mode = if (initialFullScreen) LightMode.SCREEN else LightMode.BACK_LED,
            screenFullScreenOpen = initialFullScreen,
        ),
    )
    val uiState: StateFlow<LightUiState> = _uiState.asStateFlow()

    private var signalJob: Job? = null
    private var ambientJob: Job? = null
    private var autoOffJob: Job? = null
    private var autoOffDeadlineMillis: Long? = null
    private var pendingStrobeAfterWarning = false
    private val vibrator: Vibrator? = resolveVibrator(application)

    init {
        viewModelScope.launch {
            torchController.state.collect { torchState ->
                _uiState.update { it.copy(torch = torchState) }
            }
        }
        viewModelScope.launch {
            val prefs = preferencesRepository.preferencesFlow.first().light
            val hz = SignalPatternEngine.bpmToHz(prefs.strobeBpm)
            val encoded = SignalPatternEngine.encodeMorse("SOS", prefs.morseWpm)
            _uiState.update {
                it.copy(
                    screenColorArgb = prefs.screenColorArgb,
                    screenKelvin = prefs.screenKelvin,
                    screenBrightness = prefs.screenBrightness,
                    strobeBpm = prefs.strobeBpm,
                    strobeHz = hz,
                    morseWpm = prefs.morseWpm,
                    morseTimeline = encoded.timeline,
                    autoOffMinutes = prefs.autoOffMinutes,
                    batteryGuardPercent = prefs.batteryGuardPercent,
                    favoriteSwatches = prefs.favoriteSwatches.sorted(),
                )
            }
            if (prefs.defaultLedStrength > 0) {
                torchController.setStrengthLevel(prefs.defaultLedStrength)
            }
            if (prefs.autoOffMinutes > 0 && initialFullScreen) {
                startAutoOffTimer(prefs.autoOffMinutes)
            }
        }
    }

    fun setMode(mode: LightMode) {
        _uiState.update { it.copy(mode = mode) }
    }

    fun toggleTorch() {
        stopSignal()
        val current = _uiState.value
        val nextOn = !current.torch.isOn
        val ok = torchController.setTorch(nextOn, current.torch.currentLevel)
        if (ok && nextOn) {
            ensureTimerAndBatteryActive()
        } else if (!nextOn && !current.screenFullScreenOpen) {
            cancelAutoOffTimer()
        }
    }

    fun setLedStrength(level: Int) {
        val clamped = level.coerceIn(1, _uiState.value.torch.maxLevel.coerceAtLeast(1))
        torchController.setStrengthLevel(clamped)
        viewModelScope.launch { preferencesRepository.setLightLedStrength(clamped) }
    }

    fun setScreenKelvin(kelvin: Int) {
        val safe = kelvin.coerceIn(KelvinColorMath.MIN_KELVIN, KelvinColorMath.MAX_KELVIN)
        val rgb = KelvinColorMath.kelvinToRgbInt(safe)
        _uiState.update { it.copy(screenKelvin = safe, screenColorArgb = rgb) }
        viewModelScope.launch { preferencesRepository.setLightScreenColor(rgb, safe) }
    }

    fun setScreenColor(argb: Int, kelvin: Int? = null) {
        _uiState.update {
            it.copy(
                screenColorArgb = argb,
                screenKelvin = kelvin ?: it.screenKelvin,
            )
        }
        viewModelScope.launch { preferencesRepository.setLightScreenColor(argb, kelvin) }
    }

    fun cycleScreenPreset(step: Int) {
        val currentArgb = _uiState.value.screenColorArgb
        val idx = DEFAULT_SCREEN_PRESETS.indexOfFirst { it.argb == currentArgb }
        val nextIdx = if (idx == -1) 0 else ((idx + step) % DEFAULT_SCREEN_PRESETS.size + DEFAULT_SCREEN_PRESETS.size) % DEFAULT_SCREEN_PRESETS.size
        val preset = DEFAULT_SCREEN_PRESETS[nextIdx]
        setScreenColor(preset.argb, preset.kelvin)
    }

    fun setScreenBrightness(brightness: Float) {
        val clamped = brightness.coerceIn(0.05f, 1.0f)
        _uiState.update { it.copy(screenBrightness = clamped) }
        viewModelScope.launch { preferencesRepository.setLightScreenBrightness(clamped) }
    }

    fun nudgeScreenBrightness(delta: Float) {
        setScreenBrightness(_uiState.value.screenBrightness + delta)
    }

    fun setScreenAmbientMode(mode: ScreenAmbientMode) {
        _uiState.update { it.copy(screenAmbientMode = mode, screenDisplayOnFactor = 1f) }
        restartAmbientLoopIfNeeded()
    }

    fun openFullScreenLight() {
        _uiState.update { it.copy(screenFullScreenOpen = true) }
        restartAmbientLoopIfNeeded()
        ensureTimerAndBatteryActive()
    }

    fun closeFullScreenLight() {
        ambientJob?.cancel()
        ambientJob = null
        _uiState.update { it.copy(screenFullScreenOpen = false, screenDisplayOnFactor = 1f) }
        if (!_uiState.value.torch.isOn && _uiState.value.activeSignal == SignalKind.NONE) {
            cancelAutoOffTimer()
        }
    }

    fun saveFavoriteSwatch() {
        val hex = KelvinColorMath.formatHex(_uiState.value.screenColorArgb)
        val updated = (_uiState.value.favoriteSwatches + hex).distinct().take(12)
        _uiState.update { it.copy(favoriteSwatches = updated, statusMessage = "Saved swatch $hex") }
        viewModelScope.launch { preferencesRepository.setLightFavoriteSwatches(updated.toSet()) }
    }

    fun removeFavoriteSwatch(hex: String) {
        val updated = _uiState.value.favoriteSwatches.filterNot { it == hex }
        _uiState.update { it.copy(favoriteSwatches = updated) }
        viewModelScope.launch { preferencesRepository.setLightFavoriteSwatches(updated.toSet()) }
    }

    fun setStrobeBpm(bpm: Int) {
        val safeBpm = bpm.coerceIn(SignalPatternEngine.MIN_BPM, SignalPatternEngine.MAX_BPM)
        val hz = SignalPatternEngine.bpmToHz(safeBpm)
        _uiState.update { it.copy(strobeBpm = safeBpm, strobeHz = hz) }
        viewModelScope.launch { preferencesRepository.setLightStrobeBpm(safeBpm) }
        if (_uiState.value.activeSignal == SignalKind.STROBE && hz <= SignalPatternEngine.PHOTOSENSITIVE_WARNING_HZ) {
            startStrobeInternal()
        } else if (_uiState.value.activeSignal == SignalKind.STROBE && _uiState.value.photosensitiveWarningAccepted) {
            startStrobeInternal()
        }
    }

    fun setStrobeHz(hz: Float) {
        val safeHz = hz.coerceIn(SignalPatternEngine.MIN_HZ, SignalPatternEngine.MAX_HZ)
        val bpm = SignalPatternEngine.hzToBpm(safeHz)
        _uiState.update { it.copy(strobeHz = safeHz, strobeBpm = bpm) }
        viewModelScope.launch { preferencesRepository.setLightStrobeBpm(bpm) }
        if (_uiState.value.activeSignal == SignalKind.STROBE &&
            (safeHz <= SignalPatternEngine.PHOTOSENSITIVE_WARNING_HZ || _uiState.value.photosensitiveWarningAccepted)
        ) {
            startStrobeInternal()
        }
    }

    fun setStrobeDuty(percent: Int) {
        val safe = percent.coerceIn(SignalPatternEngine.MIN_DUTY_PERCENT, SignalPatternEngine.MAX_DUTY_PERCENT)
        _uiState.update { it.copy(strobeDutyPercent = safe) }
        if (_uiState.value.activeSignal == SignalKind.STROBE) {
            startStrobeInternal()
        }
    }

    fun setMorseText(text: String) {
        val encoded = SignalPatternEngine.encodeMorse(text, _uiState.value.morseWpm)
        _uiState.update { it.copy(morseText = text, morseTimeline = encoded.timeline) }
    }

    fun setMorseWpm(wpm: Int) {
        val safe = wpm.coerceIn(SignalPatternEngine.MIN_WPM, SignalPatternEngine.MAX_WPM)
        val encoded = SignalPatternEngine.encodeMorse(_uiState.value.morseText, safe)
        _uiState.update { it.copy(morseWpm = safe, morseTimeline = encoded.timeline) }
        viewModelScope.launch { preferencesRepository.setLightMorseWpm(safe) }
    }

    fun toggleMorseLoop() {
        _uiState.update { it.copy(morseLoop = !it.morseLoop) }
    }

    fun toggleRouteLed() {
        _uiState.update { it.copy(routeLed = !it.routeLed) }
    }

    fun toggleRouteScreen() {
        _uiState.update { it.copy(routeScreen = !it.routeScreen) }
    }

    fun toggleRouteHaptic() {
        _uiState.update { it.copy(routeHaptic = !it.routeHaptic) }
    }

    fun requestStartStrobe() {
        if (_uiState.value.activeSignal == SignalKind.STROBE) {
            stopSignal()
            return
        }
        val period = SignalPatternEngine.hzToPeriodMs(_uiState.value.strobeHz)
        val timing = SignalPatternEngine.computeStrobeTiming(period, _uiState.value.strobeDutyPercent)
        if (timing.requiresPhotosensitiveWarning && !_uiState.value.photosensitiveWarningAccepted) {
            pendingStrobeAfterWarning = true
            _uiState.update { it.copy(showPhotosensitiveDialog = true) }
        } else {
            startStrobeInternal()
        }
    }

    fun confirmPhotosensitiveWarning() {
        _uiState.update { it.copy(photosensitiveWarningAccepted = true, showPhotosensitiveDialog = false) }
        if (pendingStrobeAfterWarning) {
            pendingStrobeAfterWarning = false
            startStrobeInternal()
        }
    }

    fun dismissPhotosensitiveDialog() {
        pendingStrobeAfterWarning = false
        _uiState.update { it.copy(showPhotosensitiveDialog = false) }
    }

    fun startSosMorse() {
        val wpm = _uiState.value.morseWpm
        val encoded = SignalPatternEngine.encodeSos(wpm)
        _uiState.update { it.copy(morseText = "SOS", morseTimeline = encoded.timeline, morseLoop = true) }
        startMorseInternal(encoded)
    }

    fun toggleCustomMorse() {
        if (_uiState.value.activeSignal == SignalKind.MORSE) {
            stopSignal()
            return
        }
        val encoded = SignalPatternEngine.encodeMorse(_uiState.value.morseText, _uiState.value.morseWpm)
        if (encoded.steps.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "Enter letters or digits to send Morse") }
            return
        }
        _uiState.update { it.copy(morseTimeline = encoded.timeline) }
        startMorseInternal(encoded)
    }

    fun toggleSoftBeacon() {
        if (_uiState.value.activeSignal == SignalKind.BEACON) {
            stopSignal()
            return
        }
        stopSignal()
        if (!ensureAnyOutputSelected()) return
        ensureTimerAndBatteryActive()
        _uiState.update { it.copy(activeSignal = SignalKind.BEACON) }
        signalJob = viewModelScope.launch {
            SignalPatternEngine.runBeaconLoop(
                onState = { on -> applySignalOutput(on, pulseMs = 110L) },
                delayFn = { ms -> delay(ms) },
            )
        }
    }

    fun stopSignal() {
        signalJob?.cancel()
        signalJob = null
        vibrator?.cancel()
        if (_uiState.value.activeSignal != SignalKind.NONE) {
            torchController.setTorch(false)
        }
        _uiState.update {
            it.copy(
                activeSignal = SignalKind.NONE,
                signalFlashOn = false,
                activeMorseSymbolIndex = -1,
            )
        }
        if (!_uiState.value.screenFullScreenOpen && !_uiState.value.torch.isOn) {
            cancelAutoOffTimer()
        }
    }

    fun setAutoOffMinutes(minutes: Int) {
        val safe = minutes.coerceIn(0, 240)
        _uiState.update { it.copy(autoOffMinutes = safe) }
        viewModelScope.launch { preferencesRepository.setLightAutoOffMinutes(safe) }
        if (safe == 0) {
            cancelAutoOffTimer()
        } else if (_uiState.value.torch.isOn || _uiState.value.screenFullScreenOpen || _uiState.value.activeSignal != SignalKind.NONE) {
            startAutoOffTimer(safe)
        }
    }

    fun setBatteryGuardPercent(percent: Int) {
        val safe = percent.coerceIn(0, 20)
        _uiState.update { it.copy(batteryGuardPercent = safe) }
        viewModelScope.launch { preferencesRepository.setLightBatteryGuardPercent(safe) }
    }

    fun turnAllOff() {
        stopSignal()
        torchController.setTorch(false)
        closeFullScreenLight()
        cancelAutoOffTimer()
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun startStrobeInternal() {
        signalJob?.cancel()
        if (!ensureAnyOutputSelected()) return
        val period = SignalPatternEngine.hzToPeriodMs(_uiState.value.strobeHz)
        val timing = SignalPatternEngine.computeStrobeTiming(period, _uiState.value.strobeDutyPercent)
        ensureTimerAndBatteryActive()
        _uiState.update { it.copy(activeSignal = SignalKind.STROBE) }
        signalJob = viewModelScope.launch {
            SignalPatternEngine.runStrobeLoop(
                timing = timing,
                onState = { on -> applySignalOutput(on, pulseMs = timing.onMs.coerceAtMost(120L)) },
                delayFn = { ms -> delay(ms) },
            )
        }
    }

    private fun startMorseInternal(encoded: io.github.nrshafi.kerf.tools.light.engine.EncodedMorse) {
        signalJob?.cancel()
        if (!ensureAnyOutputSelected()) return
        val unit = SignalPatternEngine.dotDurationMs(_uiState.value.morseWpm)
        val loop = _uiState.value.morseLoop
        ensureTimerAndBatteryActive()
        _uiState.update { it.copy(activeSignal = SignalKind.MORSE, activeMorseSymbolIndex = -1) }
        signalJob = viewModelScope.launch {
            SignalPatternEngine.runMorseSequence(
                encoded = encoded,
                loop = loop,
                interLoopGapMs = unit * 10L,
                onState = { active, symbolIndex ->
                    _uiState.update { it.copy(activeMorseSymbolIndex = symbolIndex) }
                    applySignalOutput(active, pulseMs = unit)
                },
                delayFn = { ms -> delay(ms) },
            )
            _uiState.update { it.copy(activeSignal = SignalKind.NONE, signalFlashOn = false, activeMorseSymbolIndex = -1) }
        }
    }

    private fun applySignalOutput(on: Boolean, pulseMs: Long) {
        val state = _uiState.value
        _uiState.update { it.copy(signalFlashOn = on) }
        if (state.routeLed) {
            torchController.setTorch(on, state.torch.currentLevel)
        }
        if (state.routeHaptic && on) {
            val v = vibrator
            if (v != null && v.hasVibrator()) {
                try {
                    v.vibrate(VibrationEffect.createOneShot(pulseMs.coerceIn(25L, 450L), VibrationEffect.DEFAULT_AMPLITUDE))
                } catch (_: SecurityException) {
                    // Ignore OEM vibration restrictions.
                }
            }
        }
    }

    private fun ensureAnyOutputSelected(): Boolean {
        val s = _uiState.value
        if (!s.routeLed && !s.routeScreen && !s.routeHaptic) {
            _uiState.update { it.copy(statusMessage = "Select at least one output (LED, Screen, or Haptic)") }
            return false
        }
        return true
    }

    private fun restartAmbientLoopIfNeeded() {
        ambientJob?.cancel()
        ambientJob = null
        val mode = _uiState.value.screenAmbientMode
        if (!_uiState.value.screenFullScreenOpen || mode == ScreenAmbientMode.STEADY) {
            _uiState.update { it.copy(screenDisplayOnFactor = 1f) }
            return
        }
        ambientJob = viewModelScope.launch {
            var step = 0
            while (true) {
                val factor = when (mode) {
                    ScreenAmbientMode.STEADY -> 1f
                    ScreenAmbientMode.CANDLE -> KelvinColorMath.candleFlickerLuminance(step++)
                    ScreenAmbientMode.BEACON -> {
                        val mod = step++ % 16
                        if (mod == 0 || mod == 2) 1f else 0.14f
                    }
                }
                _uiState.update { it.copy(screenDisplayOnFactor = factor) }
                delay(if (mode == ScreenAmbientMode.CANDLE) 90L else 120L)
            }
        }
    }

    private fun ensureTimerAndBatteryActive() {
        val minutes = _uiState.value.autoOffMinutes
        if (minutes > 0 && autoOffJob == null) {
            startAutoOffTimer(minutes)
        } else if (autoOffJob == null && _uiState.value.batteryGuardPercent > 0) {
            startMonitorLoop()
        }
    }

    private fun startAutoOffTimer(minutes: Int) {
        autoOffJob?.cancel()
        val durationMs = AutoOffTimerEngine.durationMillisForMinutes(minutes)
        autoOffDeadlineMillis = if (durationMs > 0L) System.currentTimeMillis() + durationMs else null
        startMonitorLoop()
    }

    private fun startMonitorLoop() {
        autoOffJob?.cancel()
        autoOffJob = viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val deadline = autoOffDeadlineMillis
                if (deadline != null) {
                    val remaining = AutoOffTimerEngine.remainingSeconds(deadline, now)
                    _uiState.update { it.copy(autoOffRemainingSeconds = remaining) }
                    if (AutoOffTimerEngine.isExpired(deadline, now)) {
                        autoOffDeadlineMillis = null
                        turnAllOff()
                        _uiState.update { it.copy(statusMessage = "Auto-off timer expired") }
                        break
                    }
                }
                val threshold = _uiState.value.batteryGuardPercent
                if (threshold > 0 && shouldTriggerBatteryGuard(threshold)) {
                    autoOffDeadlineMillis = null
                    turnAllOff()
                    _uiState.update { it.copy(statusMessage = "Low-battery guard turned light off (≤$threshold%)") }
                    break
                }
                delay(1_000L)
            }
        }
    }

    private fun cancelAutoOffTimer() {
        autoOffJob?.cancel()
        autoOffJob = null
        autoOffDeadlineMillis = null
        _uiState.update { it.copy(autoOffRemainingSeconds = 0L) }
    }

    private fun shouldTriggerBatteryGuard(thresholdPercent: Int): Boolean {
        return try {
            val intent = application.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?: return false
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val pct = (level * 100) / scale
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            BatteryGuardPolicy.shouldShutOff(pct, charging, thresholdPercent)
        } catch (_: RuntimeException) {
            false
        }
    }

    override fun onCleared() {
        signalJob?.cancel()
        ambientJob?.cancel()
        autoOffJob?.cancel()
        vibrator?.cancel()
    }

    private fun resolveVibrator(app: Application): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            app.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            app.getSystemService(Vibrator::class.java)
        }
    }

    class Factory(
        private val application: Application,
        private val torchController: TorchController,
        private val preferencesRepository: AppPreferencesRepository,
        private val initialFullScreen: Boolean = false,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LightViewModel(application, torchController, preferencesRepository, initialFullScreen) as T
        }
    }
}
