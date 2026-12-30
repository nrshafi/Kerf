package io.github.nrshafi.kerf.tools.light.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.tools.light.engine.AutoOffTimerEngine
import io.github.nrshafi.kerf.tools.light.engine.KelvinColorMath
import io.github.nrshafi.kerf.tools.light.engine.SignalPatternEngine
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LightScreen(
    state: LightUiState,
    onBack: () -> Unit,
    onModeChange: (LightMode) -> Unit,
    onToggleTorch: () -> Unit,
    onLedStrengthChange: (Int) -> Unit,
    onScreenKelvinChange: (Int) -> Unit,
    onScreenColorChange: (Int, Int?) -> Unit,
    onScreenBrightnessChange: (Float) -> Unit,
    onNudgeScreenBrightness: (Float) -> Unit,
    onCyclePreset: (Int) -> Unit,
    onScreenAmbientChange: (ScreenAmbientMode) -> Unit,
    onOpenFullScreen: () -> Unit,
    onCloseFullScreen: () -> Unit,
    onSaveFavoriteSwatch: () -> Unit,
    onRemoveFavoriteSwatch: (String) -> Unit,
    onStrobeBpmChange: (Int) -> Unit,
    onStrobeHzChange: (Float) -> Unit,
    onStrobeDutyChange: (Int) -> Unit,
    onMorseTextChange: (String) -> Unit,
    onMorseWpmChange: (Int) -> Unit,
    onToggleMorseLoop: () -> Unit,
    onToggleRouteLed: () -> Unit,
    onToggleRouteScreen: () -> Unit,
    onToggleRouteHaptic: () -> Unit,
    onRequestStartStrobe: () -> Unit,
    onConfirmPhotosensitive: () -> Unit,
    onDismissPhotosensitive: () -> Unit,
    onStartSos: () -> Unit,
    onToggleCustomMorse: () -> Unit,
    onToggleSoftBeacon: () -> Unit,
    onStopSignal: () -> Unit,
    onAutoOffMinutesChange: (Int) -> Unit,
    onBatteryGuardChange: (Int) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showCustomTimerDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onStatusMessageShown()
    }

    if (state.screenFullScreenOpen) {
        FullScreenLightOverlay(
            colorArgb = state.screenColorArgb,
            brightness = state.screenBrightness,
            displayOnFactor = state.screenDisplayOnFactor,
            isSignalScreenFlash = state.activeSignal != SignalKind.NONE && state.routeScreen,
            signalFlashOn = state.signalFlashOn,
            onBrightnessChange = onScreenBrightnessChange,
            onNudgeBrightness = onNudgeScreenBrightness,
            onCyclePreset = onCyclePreset,
            onExit = onCloseFullScreen,
        )
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_light_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    LightMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = state.mode == mode,
                            onClick = { onModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = LightMode.entries.size),
                        ) {
                            Text(text = mode.label, maxLines = 1)
                        }
                    }
                }
            }

            if (state.autoOffRemainingSeconds > 0L) {
                item {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Auto-off in ${AutoOffTimerEngine.formatCountdown(state.autoOffRemainingSeconds)}",
                                style = LocalKerfTypography.current.monoMetric,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            TextButton(onClick = { onAutoOffMinutesChange(0) }) {
                                Text(text = "Cancel")
                            }
                        }
                    }
                }
            }

            if (state.mode == LightMode.BACK_LED || state.mode == LightMode.DUAL) {
                item {
                    BackLedPanel(
                        state = state,
                        onToggleTorch = onToggleTorch,
                        onLedStrengthChange = onLedStrengthChange,
                    )
                }
            }

            if (state.mode == LightMode.SCREEN || state.mode == LightMode.DUAL) {
                item {
                    ScreenLightPanel(
                        state = state,
                        onScreenKelvinChange = onScreenKelvinChange,
                        onScreenColorChange = onScreenColorChange,
                        onScreenBrightnessChange = onScreenBrightnessChange,
                        onScreenAmbientChange = onScreenAmbientChange,
                        onOpenFullScreen = onOpenFullScreen,
                        onSaveFavoriteSwatch = onSaveFavoriteSwatch,
                        onRemoveFavoriteSwatch = onRemoveFavoriteSwatch,
                    )
                }
            }

            if (state.mode == LightMode.SIGNAL) {
                item {
                    SignalPanel(
                        state = state,
                        onStrobeBpmChange = onStrobeBpmChange,
                        onStrobeHzChange = onStrobeHzChange,
                        onStrobeDutyChange = onStrobeDutyChange,
                        onMorseTextChange = onMorseTextChange,
                        onMorseWpmChange = onMorseWpmChange,
                        onToggleMorseLoop = onToggleMorseLoop,
                        onToggleRouteLed = onToggleRouteLed,
                        onToggleRouteScreen = onToggleRouteScreen,
                        onToggleRouteHaptic = onToggleRouteHaptic,
                        onRequestStartStrobe = onRequestStartStrobe,
                        onStartSos = onStartSos,
                        onToggleCustomMorse = onToggleCustomMorse,
                        onToggleSoftBeacon = onToggleSoftBeacon,
                        onStopSignal = onStopSignal,
                        onOpenFullScreen = onOpenFullScreen,
                    )
                }
            }

            item {
                TimerAndBatteryGuardCard(
                    autoOffMinutes = state.autoOffMinutes,
                    batteryGuardPercent = state.batteryGuardPercent,
                    onAutoOffMinutesChange = onAutoOffMinutesChange,
                    onOpenCustomTimer = { showCustomTimerDialog = true },
                    onBatteryGuardChange = onBatteryGuardChange,
                )
            }
        }
    }

    if (state.showPhotosensitiveDialog) {
        AlertDialog(
            onDismissRequest = onDismissPhotosensitive,
            title = { Text(text = "Photosensitive warning") },
            text = {
                Text(
                    text = "This strobe frequency exceeds 3 Hz and may trigger discomfort or seizures in people with photosensitive epilepsy. Continue for this session?",
                )
            },
            confirmButton = {
                Button(onClick = onConfirmPhotosensitive) {
                    Text(text = "Continue")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissPhotosensitive) {
                    Text(text = "Cancel")
                }
            },
        )
    }

    if (showCustomTimerDialog) {
        var minutesText by remember { mutableStateOf(if (state.autoOffMinutes > 0) state.autoOffMinutes.toString() else "2") }
        AlertDialog(
            onDismissRequest = { showCustomTimerDialog = false },
            title = { Text(text = "Custom auto-off minutes") },
            text = {
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { minutesText = it.filter { ch -> ch.isDigit() } },
                    label = { Text(text = "Minutes (1–240)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = minutesText.toIntOrNull()?.coerceIn(1, 240) ?: 1
                        onAutoOffMinutesChange(parsed)
                        showCustomTimerDialog = false
                    },
                ) {
                    Text(text = "Set timer")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomTimerDialog = false }) {
                    Text(text = "Cancel")
                }
            },
        )
    }
}

@Composable
private fun BackLedPanel(
    state: LightUiState,
    onToggleTorch: () -> Unit,
    onLedStrengthChange: (Int) -> Unit,
) {
    val torch = state.torch
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = if (torch.isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = 2.dp,
                    color = if (torch.isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .size(136.dp)
                    .clickable(enabled = torch.isAvailable) { onToggleTorch() },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            painter = painterResource(R.drawable.ic_power),
                            contentDescription = if (torch.isOn) "Turn torch off" else "Turn torch on",
                            tint = if (torch.isOn) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(44.dp),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (torch.isOn) "ON" else "OFF",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (torch.isOn) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            torch.statusNotice?.let { notice ->
                MetricChip(
                    text = notice,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            }

            if (torch.supportsStrengthControl) {
                Text(
                    text = "LED brightness level: ${torch.currentLevel} / ${torch.maxLevel}",
                    style = LocalKerfTypography.current.monoMetric,
                )
                val maxF = torch.maxLevel.toFloat()
                val strengthState = rememberSliderState(
                    value = torch.currentLevel.toFloat().coerceIn(1f, maxF),
                    trackRange = 1f..maxF,
                )
                LaunchedEffect(torch.currentLevel) {
                    if (strengthState.value.roundToInt() != torch.currentLevel) {
                        strengthState.value = torch.currentLevel.toFloat().coerceIn(1f, maxF)
                    }
                }
                Slider(
                    state = strengthState,
                    onValueChange = { v ->
                        strengthState.value = v
                        onLedStrengthChange(v.roundToInt())
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val lowLvl = 1
                    val medLvl = ((torch.maxLevel + 1) / 2).coerceIn(1, torch.maxLevel)
                    val maxLvl = torch.maxLevel
                    FilledTonalButton(onClick = { onLedStrengthChange(lowLvl) }) { Text(text = "Low") }
                    FilledTonalButton(onClick = { onLedStrengthChange(medLvl) }) { Text(text = "Med") }
                    FilledTonalButton(onClick = { onLedStrengthChange(maxLvl) }) { Text(text = "Max") }
                }
            } else {
                MetricChip(text = "Fixed-strength flash hardware (API 33+ dimming not reported)")
            }
        }
    }
}

@Composable
private fun ScreenLightPanel(
    state: LightUiState,
    onScreenKelvinChange: (Int) -> Unit,
    onScreenColorChange: (Int, Int?) -> Unit,
    onScreenBrightnessChange: (Float) -> Unit,
    onScreenAmbientChange: (ScreenAmbientMode) -> Unit,
    onOpenFullScreen: () -> Unit,
    onSaveFavoriteSwatch: () -> Unit,
    onRemoveFavoriteSwatch: (String) -> Unit,
) {
    val hsv = remember(state.screenColorArgb) { KelvinColorMath.rgbIntToHsv(state.screenColorArgb) }
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "Screen light", style = MaterialTheme.typography.titleMedium)
                MetricChip(text = KelvinColorMath.formatHex(state.screenColorArgb))
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = Color(state.screenColorArgb),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clickable(onClick = onOpenFullScreen),
            ) {}

            Button(onClick = onOpenFullScreen, modifier = Modifier.fillMaxWidth()) {
                Icon(painter = painterResource(R.drawable.ic_fullscreen), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Launch full screen")
            }

            Text(text = "Color temperature: ${state.screenKelvin}K", style = LocalKerfTypography.current.monoMetric)
            val kelvinSlider = rememberSliderState(
                value = state.screenKelvin.toFloat(),
                trackRange = KelvinColorMath.MIN_KELVIN.toFloat()..KelvinColorMath.MAX_KELVIN.toFloat(),
            )
            LaunchedEffect(state.screenKelvin) {
                if (kelvinSlider.value.roundToInt() != state.screenKelvin) {
                    kelvinSlider.value = state.screenKelvin.toFloat()
                }
            }
            Slider(
                state = kelvinSlider,
                onValueChange = { v ->
                    kelvinSlider.value = v
                    onScreenKelvinChange(v.roundToInt())
                },
            )

            Text(
                text = "Screen brightness: ${(state.screenBrightness * 100f).roundToInt()}%",
                style = LocalKerfTypography.current.monoMetric,
            )
            val brightSlider = rememberSliderState(
                value = state.screenBrightness,
                trackRange = 0.05f..1.0f,
            )
            LaunchedEffect(state.screenBrightness) {
                if (kotlin.math.abs(brightSlider.value - state.screenBrightness) > 0.01f) {
                    brightSlider.value = state.screenBrightness
                }
            }
            Slider(
                state = brightSlider,
                onValueChange = { v ->
                    brightSlider.value = v
                    onScreenBrightnessChange(v)
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DEFAULT_SCREEN_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = state.screenColorArgb == preset.argb,
                        onClick = { onScreenColorChange(preset.argb, preset.kelvin) },
                        label = { Text(text = preset.label) },
                    )
                }
            }

            Text(text = "Ambient mode", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScreenAmbientMode.entries.forEach { ambient ->
                    FilterChip(
                        selected = state.screenAmbientMode == ambient,
                        onClick = { onScreenAmbientChange(ambient) },
                        label = { Text(text = ambient.label) },
                    )
                }
            }

            Text(
                text = "Custom HSV color",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            val hueState = rememberSliderState(value = hsv.hue, trackRange = 0f..360f)
            LaunchedEffect(hsv.hue) {
                if (kotlin.math.abs(hueState.value - hsv.hue) > 1f) hueState.value = hsv.hue
            }
            Text(text = "Hue: ${hsv.hue.roundToInt()}°", style = MaterialTheme.typography.bodySmall)
            Slider(
                state = hueState,
                onValueChange = { h ->
                    hueState.value = h
                    onScreenColorChange(KelvinColorMath.hsvToRgbInt(h, hsv.saturation.coerceAtLeast(0.6f), 1f), null)
                },
            )
            val satState = rememberSliderState(value = hsv.saturation, trackRange = 0f..1f)
            LaunchedEffect(hsv.saturation) {
                if (kotlin.math.abs(satState.value - hsv.saturation) > 0.02f) satState.value = hsv.saturation
            }
            Text(text = "Saturation: ${(hsv.saturation * 100f).roundToInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                state = satState,
                onValueChange = { s ->
                    satState.value = s
                    onScreenColorChange(KelvinColorMath.hsvToRgbInt(hsv.hue, s, 1f), null)
                },
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = onSaveFavoriteSwatch) {
                    Text(text = "Save swatch")
                }
                state.favoriteSwatches.forEach { hex ->
                    val argb = KelvinColorMath.parseHexColor(hex) ?: return@forEach
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                            .clickable { onScreenColorChange(argb, null) },
                    )
                }
                if (state.favoriteSwatches.isNotEmpty()) {
                    TextButton(onClick = { onRemoveFavoriteSwatch(state.favoriteSwatches.last()) }) {
                        Text(text = "Remove last")
                    }
                }
            }
        }
    }
}

@Composable
private fun SignalPanel(
    state: LightUiState,
    onStrobeBpmChange: (Int) -> Unit,
    onStrobeHzChange: (Float) -> Unit,
    onStrobeDutyChange: (Int) -> Unit,
    onMorseTextChange: (String) -> Unit,
    onMorseWpmChange: (Int) -> Unit,
    onToggleMorseLoop: () -> Unit,
    onToggleRouteLed: () -> Unit,
    onToggleRouteScreen: () -> Unit,
    onToggleRouteHaptic: () -> Unit,
    onRequestStartStrobe: () -> Unit,
    onStartSos: () -> Unit,
    onToggleCustomMorse: () -> Unit,
    onToggleSoftBeacon: () -> Unit,
    onStopSignal: () -> Unit,
    onOpenFullScreen: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text = "Output channels", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = state.routeLed, onClick = onToggleRouteLed, label = { Text(text = "Back LED") })
                    FilterChip(selected = state.routeScreen, onClick = onToggleRouteScreen, label = { Text(text = "Screen flash") })
                    FilterChip(selected = state.routeHaptic, onClick = onToggleRouteHaptic, label = { Text(text = "Haptic") })
                }
                if (state.routeScreen && state.activeSignal != SignalKind.NONE) {
                    OutlinedButton(onClick = onOpenFullScreen) {
                        Text(text = "Show full-screen signal")
                    }
                }
            }
        }

        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "Strobe", style = MaterialTheme.typography.titleMedium)
                    MetricChip(text = "${state.strobeBpm} BPM • ${"%.1f".format(state.strobeHz)} Hz")
                }

                val bpmState = rememberSliderState(
                    value = state.strobeBpm.toFloat(),
                    trackRange = SignalPatternEngine.MIN_BPM.toFloat()..SignalPatternEngine.MAX_BPM.toFloat(),
                )
                LaunchedEffect(state.strobeBpm) {
                    if (bpmState.value.roundToInt() != state.strobeBpm) bpmState.value = state.strobeBpm.toFloat()
                }
                Text(text = "BPM (10–600)", style = MaterialTheme.typography.bodySmall)
                Slider(
                    state = bpmState,
                    onValueChange = { v ->
                        bpmState.value = v
                        onStrobeBpmChange(v.roundToInt())
                    },
                )

                val hzState = rememberSliderState(
                    value = state.strobeHz,
                    trackRange = SignalPatternEngine.MIN_HZ..SignalPatternEngine.MAX_HZ,
                )
                LaunchedEffect(state.strobeHz) {
                    if (kotlin.math.abs(hzState.value - state.strobeHz) > 0.1f) hzState.value = state.strobeHz
                }
                Text(text = "Hz (0.5–20.0)", style = MaterialTheme.typography.bodySmall)
                Slider(
                    state = hzState,
                    onValueChange = { v ->
                        hzState.value = v
                        onStrobeHzChange(v)
                    },
                )

                val dutyState = rememberSliderState(
                    value = state.strobeDutyPercent.toFloat(),
                    trackRange = SignalPatternEngine.MIN_DUTY_PERCENT.toFloat()..SignalPatternEngine.MAX_DUTY_PERCENT.toFloat(),
                )
                LaunchedEffect(state.strobeDutyPercent) {
                    if (dutyState.value.roundToInt() != state.strobeDutyPercent) dutyState.value = state.strobeDutyPercent.toFloat()
                }
                Text(text = "Duty cycle: ${state.strobeDutyPercent}%", style = MaterialTheme.typography.bodySmall)
                Slider(
                    state = dutyState,
                    onValueChange = { v ->
                        dutyState.value = v
                        onStrobeDutyChange(v.roundToInt())
                    },
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRequestStartStrobe, modifier = Modifier.weight(1f)) {
                        Text(text = if (state.activeSignal == SignalKind.STROBE) "Stop strobe" else "Start strobe")
                    }
                    OutlinedButton(onClick = onToggleSoftBeacon) {
                        Text(text = if (state.activeSignal == SignalKind.BEACON) "Stop beacon" else "Soft beacon")
                    }
                }
            }
        }

        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text = "SOS & Morse code", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.morseText,
                    onValueChange = onMorseTextChange,
                    label = { Text(text = "Message") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val highlighted = buildAnnotatedString {
                    state.morseTimeline.forEachIndexed { idx, ch ->
                        if (idx == state.activeMorseSymbolIndex) {
                            withStyle(
                                SpanStyle(
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    background = MaterialTheme.colorScheme.primaryContainer,
                                ),
                            ) {
                                append(ch)
                            }
                        } else {
                            append(ch)
                        }
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (state.morseTimeline.isEmpty()) androidx.compose.ui.text.AnnotatedString("—") else highlighted,
                        style = LocalKerfTypography.current.monoMetricLarge,
                        modifier = Modifier.padding(12.dp),
                    )
                }

                val wpmState = rememberSliderState(
                    value = state.morseWpm.toFloat(),
                    trackRange = SignalPatternEngine.MIN_WPM.toFloat()..SignalPatternEngine.MAX_WPM.toFloat(),
                )
                LaunchedEffect(state.morseWpm) {
                    if (wpmState.value.roundToInt() != state.morseWpm) wpmState.value = state.morseWpm.toFloat()
                }
                Text(text = "Speed: ${state.morseWpm} WPM", style = MaterialTheme.typography.bodySmall)
                Slider(
                    state = wpmState,
                    onValueChange = { v ->
                        wpmState.value = v
                        onMorseWpmChange(v.roundToInt())
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "Loop Morse message", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = state.morseLoop, onCheckedChange = { onToggleMorseLoop() })
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onStartSos, modifier = Modifier.weight(1f)) {
                        Text(text = "SOS")
                    }
                    FilledTonalButton(onClick = onToggleCustomMorse, modifier = Modifier.weight(1f)) {
                        Text(text = if (state.activeSignal == SignalKind.MORSE) "Stop" else "Transmit")
                    }
                }
                if (state.activeSignal != SignalKind.NONE) {
                    TextButton(onClick = onStopSignal, modifier = Modifier.align(Alignment.End)) {
                        Text(text = "Stop all signaling")
                    }
                }
            }
        }
    }
}

@Composable
private fun TimerAndBatteryGuardCard(
    autoOffMinutes: Int,
    batteryGuardPercent: Int,
    onAutoOffMinutesChange: (Int) -> Unit,
    onOpenCustomTimer: () -> Unit,
    onBatteryGuardChange: (Int) -> Unit,
) {
    val presets = listOf(0, 1, 5, 10, 15, 30)
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = "Auto-off timer", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                presets.forEach { mins ->
                    FilterChip(
                        selected = autoOffMinutes == mins,
                        onClick = { onAutoOffMinutesChange(mins) },
                        label = { Text(text = if (mins == 0) "Off" else "${mins}m") },
                    )
                }
                OutlinedButton(onClick = onOpenCustomTimer) {
                    Text(text = "Custom")
                }
            }

            Text(text = "Low-battery cutoff", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0, 5, 10).forEach { pct ->
                    FilterChip(
                        selected = batteryGuardPercent == pct,
                        onClick = { onBatteryGuardChange(pct) },
                        label = { Text(text = if (pct == 0) "Off" else "Below $pct%") },
                    )
                }
            }
        }
    }
}
