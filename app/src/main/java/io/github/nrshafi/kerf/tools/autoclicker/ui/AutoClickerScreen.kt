package io.github.nrshafi.kerf.tools.autoclicker.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.plugin.LocalVolumeKeyRegistry
import io.github.nrshafi.kerf.core.plugin.VolumeKeyDirection
import io.github.nrshafi.kerf.core.shizuku.ShizukuState
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickMode
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import io.github.nrshafi.kerf.tools.autoclicker.domain.GlobalNavAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.HumanizationConfig
import io.github.nrshafi.kerf.tools.autoclicker.domain.NormalizedPoint
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopCondition
import io.github.nrshafi.kerf.tools.autoclicker.engine.CoordinateMapper
import io.github.nrshafi.kerf.tools.autoclicker.service.ExecutionMode
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoClickerScreen(
    state: AutoClickerUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onStartProfile: (String) -> Unit,
    onQuickSingleTarget: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStopExecution: () -> Unit,
    onCreateProfile: () -> Unit,
    onOpenEditor: (String) -> Unit,
    onCloseEditor: () -> Unit,
    onDuplicateProfile: (ClickProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onUpdateProfile: ((ClickProfile) -> ClickProfile) -> Unit,
    onAddStep: (String) -> Unit,
    onUpdateStep: (String, (ClickStep) -> ClickStep) -> Unit,
    onMoveStep: (String, Int) -> Unit,
    onDeleteStep: (String) -> Unit,
    onUpdateHumanization: ((HumanizationConfig) -> HumanizationConfig) -> Unit,
    onSetStopCondition: (StopCondition) -> Unit,
    onExportProfile: (ClickProfile, String) -> Unit,
    onImportProfile: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val volumeKeyRegistry = LocalVolumeKeyRegistry.current
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingExportProfile by remember { mutableStateOf<ClickProfile?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(volumeKeyRegistry, state.runtime.isActive) {
        val registry = volumeKeyRegistry
        val handler = io.github.nrshafi.kerf.core.plugin.VolumeKeyHandler { dir ->
            if (dir == VolumeKeyDirection.DOWN) {
                onStopExecution()
                true
            } else {
                false
            }
        }
        if (registry != null && state.runtime.isActive) {
            registry.register(handler)
        }
        onDispose {
            registry?.unregister(handler)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onStatusMessageShown()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val profile = pendingExportProfile
        pendingExportProfile = null
        if (uri != null && profile != null) {
            onExportProfile(profile, uri.toString())
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { onImportProfile(it.toString()) } }

    val editing = state.editingProfile
    if (editing != null) {
        BackHandler { onCloseEditor() }
        ProfileEditorScreen(
            profile = editing,
            shizukuReady = state.shizukuReady,
            shizukuStatusLabel = state.shizukuStatusLabel,
            isActive = state.runtime.isActive && state.runtime.activeProfileId == editing.id,
            onBack = onCloseEditor,
            onStartProfile = { onStartProfile(editing.id) },
            onStopExecution = onStopExecution,
            onExport = {
                pendingExportProfile = editing
                exportLauncher.launch("kerf_autoclicker_${editing.name.lowercase().replace(Regex("[^a-z0-9]+"), "_")}.json")
            },
            onUpdateProfile = onUpdateProfile,
            onAddStep = onAddStep,
            onUpdateStep = onUpdateStep,
            onMoveStep = onMoveStep,
            onDeleteStep = onDeleteStep,
            onUpdateHumanization = onUpdateHumanization,
            onSetStopCondition = onSetStopCondition,
        )
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_autoclicker_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                        Icon(painter = painterResource(R.drawable.ic_open), contentDescription = "Import profile JSON")
                    }
                    IconButton(onClick = onCreateProfile) {
                        Icon(painter = painterResource(R.drawable.ic_add), contentDescription = "New profile")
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
                ShizukuStatusCard(
                    state = state,
                    onRefresh = onResume,
                    onRequestPermission = onRequestShizukuPermission,
                    onOpenShizuku = onOpenShizukuApp,
                    onTogglePlayPause = onTogglePlayPause,
                    onStopExecution = onStopExecution,
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onQuickSingleTarget,
                        enabled = state.shizukuReady,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_play), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Quick single tap")
                    }
                    FilledTonalButton(
                        onClick = onCreateProfile,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "New sequence")
                    }
                }
            }

            item {
                Text(
                    text = "Saved profiles (${state.profiles.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            items(state.profiles, key = { it.id }) { profile ->
                val isActive = state.runtime.isActive && state.runtime.activeProfileId == profile.id
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenEditor(profile.id) },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(
                        1.dp,
                        if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    ),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${profile.steps.size} step(s) • ${profile.mode.label} • ${profile.startDelaySeconds}s delay",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isActive) {
                                val badge = when (state.runtime.executionMode) {
                                    ExecutionMode.COUNTDOWN -> "In ${state.runtime.countdownSeconds}s"
                                    ExecutionMode.PAUSED -> "Paused"
                                    else -> "Running"
                                }
                                MetricChip(
                                    text = badge,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { if (isActive) onStopExecution() else onStartProfile(profile.id) },
                                enabled = isActive || state.shizukuReady,
                            ) {
                                Text(text = if (isActive) "Stop" else "Run")
                            }
                            OutlinedButton(onClick = { onOpenEditor(profile.id) }) {
                                Text(text = "Edit")
                            }
                            IconButton(onClick = { onDuplicateProfile(profile) }) {
                                Icon(painter = painterResource(R.drawable.ic_copy), contentDescription = "Duplicate profile")
                            }
                            IconButton(
                                onClick = {
                                    pendingExportProfile = profile
                                    exportLauncher.launch("kerf_autoclicker_${profile.id.take(8)}.json")
                                },
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_share), contentDescription = "Export profile JSON")
                            }
                            IconButton(onClick = { onDeleteProfile(profile.id) }) {
                                Icon(painter = painterResource(R.drawable.ic_delete), contentDescription = "Delete profile")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuStatusCard(
    state: AutoClickerUiState,
    onRefresh: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStopExecution: () -> Unit,
) {
    val semantic = LocalKerfColors.current
    val ready = state.shizukuReady
    val statusText = when {
        state.runtime.executionMode == ExecutionMode.COUNTDOWN -> "Starting in ${state.runtime.countdownSeconds}s"
        state.runtime.executionMode == ExecutionMode.RUNNING -> "Running"
        state.runtime.executionMode == ExecutionMode.PAUSED -> "Paused"
        ready -> state.shizukuStatusLabel
        else -> state.shizukuStatusLabel
    }
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (ready) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            },
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "Shizuku input bridge", style = MaterialTheme.typography.titleMedium)
                MetricChip(
                    text = statusText,
                    containerColor = if (ready) semantic.savingsContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (ready) semantic.savings else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = "Runs taps, holds, swipes, and key actions through Shizuku shell input. Zero AccessibilityService, zero screen reading, and zero SYSTEM_ALERT_WINDOW permission.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Switch apps during the start countdown. To stop while outside Kerf, tap the Auto Clicker Quick Settings tile or lock the screen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.runtime.completedCycles > 0 && state.runtime.executionMode == ExecutionMode.RUNNING) {
                MetricChip(text = "Cycles: ${state.runtime.completedCycles}")
            }
            state.runtime.lastStopReason?.let { reason ->
                MetricChip(text = "Last stop: ${reason.label}")
            }
            if (state.runtime.orientationWarning) {
                MetricChip(
                    text = "Orientation changed — stopped safely",
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (state.shizukuState) {
                    ShizukuState.PermissionRequired -> {
                        Button(onClick = onRequestPermission) {
                            Text(text = "Authorize Shizuku")
                        }
                        OutlinedButton(onClick = onRefresh) {
                            Text(text = "Refresh")
                        }
                    }
                    ShizukuState.NotRunning, is ShizukuState.Outdated -> {
                        Button(onClick = onOpenShizuku) {
                            Text(text = "Open Shizuku")
                        }
                        OutlinedButton(onClick = onRefresh) {
                            Text(text = "Refresh")
                        }
                    }
                    ShizukuState.NotInstalled -> {
                        OutlinedButton(onClick = onRefresh) {
                            Text(text = "Refresh")
                        }
                    }
                    is ShizukuState.Ready -> {
                        if (state.runtime.isActive) {
                            Button(onClick = onStopExecution) {
                                Text(text = "Stop clicking")
                            }
                            if (state.runtime.executionMode == ExecutionMode.RUNNING ||
                                state.runtime.executionMode == ExecutionMode.PAUSED
                            ) {
                                OutlinedButton(onClick = onTogglePlayPause) {
                                    Text(text = if (state.runtime.executionMode == ExecutionMode.PAUSED) "Resume" else "Pause")
                                }
                            }
                        } else {
                            OutlinedButton(onClick = onRefresh) {
                                Text(text = "Refresh status")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileEditorScreen(
    profile: ClickProfile,
    shizukuReady: Boolean,
    shizukuStatusLabel: String,
    isActive: Boolean,
    onBack: () -> Unit,
    onStartProfile: () -> Unit,
    onStopExecution: () -> Unit,
    onExport: () -> Unit,
    onUpdateProfile: ((ClickProfile) -> ClickProfile) -> Unit,
    onAddStep: (String) -> Unit,
    onUpdateStep: (String, (ClickStep) -> ClickStep) -> Unit,
    onMoveStep: (String, Int) -> Unit,
    onDeleteStep: (String) -> Unit,
    onUpdateHumanization: ((HumanizationConfig) -> HumanizationConfig) -> Unit,
    onSetStopCondition: (StopCondition) -> Unit,
) {
    val mono = LocalKerfTypography.current.monoPath
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(text = "Edit profile") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onExport) {
                        Icon(painter = painterResource(R.drawable.ic_share), contentDescription = "Export JSON")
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
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = profile.name,
                            onValueChange = { name -> onUpdateProfile { it.copy(name = name) } },
                            label = { Text(text = "Profile name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = { if (isActive) onStopExecution() else onStartProfile() },
                            enabled = isActive || shizukuReady,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = when {
                                    isActive -> "Stop clicking"
                                    shizukuReady -> "Run via Shizuku (${profile.startDelaySeconds}s delay)"
                                    else -> "Shizuku required ($shizukuStatusLabel)"
                                },
                            )
                        }
                        Text(text = "Mode", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ClickMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = profile.mode == mode,
                                    onClick = { onUpdateProfile { it.copy(mode = mode) } },
                                    label = { Text(text = mode.label) },
                                )
                            }
                        }
                        Text(text = "Start countdown", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0, 3, 5, 10).forEach { seconds ->
                                FilterChip(
                                    selected = profile.startDelaySeconds == seconds,
                                    onClick = { onUpdateProfile { it.copy(startDelaySeconds = seconds) } },
                                    label = { Text(text = "${seconds}s") },
                                )
                            }
                        }
                    }
                }
            }

            item {
                StopConditionCard(profile = profile, onSetStopCondition = onSetStopCondition)
            }

            item {
                HumanizationAndSafetyCard(
                    profile = profile,
                    onUpdateHumanization = onUpdateHumanization,
                    onUpdateProfile = onUpdateProfile,
                )
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Step timeline (${profile.steps.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            "TAP" to "+ Tap",
                            "HOLD" to "+ Hold",
                            "SWIPE" to "+ Swipe",
                            "MULTITAP" to "+ Multi-tap",
                            "BACK" to "+ Back",
                            "HOME" to "+ Home",
                            "RECENTS" to "+ Recents",
                            "DELAY" to "+ Delay",
                        ).forEach { (kind, label) ->
                            FilledTonalButton(onClick = { onAddStep(kind) }) {
                                Text(text = label)
                            }
                        }
                    }
                }
            }

            itemsIndexed(profile.steps.sortedBy { it.order }, key = { _, s -> s.id }) { idx, step ->
                StepEditorCard(
                    step = step,
                    index = idx,
                    totalCount = profile.steps.size,
                    monoStyle = mono,
                    onUpdate = { transform -> onUpdateStep(step.id, transform) },
                    onMoveUp = { onMoveStep(step.id, -1) },
                    onMoveDown = { onMoveStep(step.id, 1) },
                    onDelete = { onDeleteStep(step.id) },
                )
            }
        }
    }
}

@Composable
private fun StopConditionCard(
    profile: ClickProfile,
    onSetStopCondition: (StopCondition) -> Unit,
) {
    val isInf = profile.stopCondition is StopCondition.Infinite
    val isCycles = profile.stopCondition is StopCondition.Cycles
    val isDur = profile.stopCondition is StopCondition.Duration
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = "Stop condition", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = isInf, onClick = { onSetStopCondition(StopCondition.Infinite) }, label = { Text(text = "Infinite") })
                FilterChip(selected = isCycles, onClick = { onSetStopCondition(StopCondition.Cycles(10)) }, label = { Text(text = "Cycles") })
                FilterChip(selected = isDur, onClick = { onSetStopCondition(StopCondition.Duration(60_000L)) }, label = { Text(text = "Duration") })
            }
            when (val cond = profile.stopCondition) {
                is StopCondition.Cycles -> {
                    OutlinedTextField(
                        value = cond.count.toString(),
                        onValueChange = { raw ->
                            raw.toIntOrNull()?.coerceIn(1, 100_000)?.let { onSetStopCondition(StopCondition.Cycles(it)) }
                        },
                        label = { Text(text = "Total cycles") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is StopCondition.Duration -> {
                    OutlinedTextField(
                        value = (cond.durationMillis / 1_000L).toString(),
                        onValueChange = { raw ->
                            raw.toLongOrNull()?.coerceIn(1L, 86_400L)?.let { onSetStopCondition(StopCondition.Duration(it * 1_000L)) }
                        },
                        label = { Text(text = "Duration (seconds)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                StopCondition.Infinite -> Unit
            }
        }
    }
}

@Composable
private fun HumanizationAndSafetyCard(
    profile: ClickProfile,
    onUpdateHumanization: ((HumanizationConfig) -> HumanizationConfig) -> Unit,
    onUpdateProfile: ((ClickProfile) -> ClickProfile) -> Unit,
) {
    val h = profile.humanization
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = "Humanization & safety", style = MaterialTheme.typography.titleSmall)

            Text(text = "Delay jitter: ±${h.delayJitterPercent}%", style = MaterialTheme.typography.bodySmall)
            val jitterSlider = rememberSliderState(value = h.delayJitterPercent.toFloat(), trackRange = 0f..40f)
            LaunchedEffect(h.delayJitterPercent) {
                if (jitterSlider.value.roundToInt() != h.delayJitterPercent) jitterSlider.value = h.delayJitterPercent.toFloat()
            }
            Slider(state = jitterSlider, onValueChange = { v ->
                jitterSlider.value = v
                onUpdateHumanization { it.copy(delayJitterPercent = v.roundToInt()) }
            })

            Text(text = "Position scatter: ±${h.positionScatterPx} px", style = MaterialTheme.typography.bodySmall)
            val scatterSlider = rememberSliderState(value = h.positionScatterPx.toFloat(), trackRange = 0f..30f)
            LaunchedEffect(h.positionScatterPx) {
                if (scatterSlider.value.roundToInt() != h.positionScatterPx) scatterSlider.value = h.positionScatterPx.toFloat()
            }
            Slider(state = scatterSlider, onValueChange = { v ->
                scatterSlider.value = v
                onUpdateHumanization { it.copy(positionScatterPx = v.roundToInt()) }
            })

            Text(text = "Duration variance: ±${h.durationVarianceMs} ms", style = MaterialTheme.typography.bodySmall)
            val durSlider = rememberSliderState(value = h.durationVarianceMs.toFloat(), trackRange = 0f..40f)
            LaunchedEffect(h.durationVarianceMs) {
                if (durSlider.value.roundToInt() != h.durationVarianceMs) durSlider.value = h.durationVarianceMs.toFloat()
            }
            Slider(state = durSlider, onValueChange = { v ->
                durSlider.value = v
                onUpdateHumanization { it.copy(durationVarianceMs = v.roundToInt()) }
            })

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = "Volume Down stop (inside Kerf)", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = profile.volumeKeyStopEnabled,
                    onCheckedChange = { checked -> onUpdateProfile { it.copy(volumeKeyStopEnabled = checked) } },
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(text = "Stop on screen off", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = profile.stopOnScreenOff,
                    onCheckedChange = { checked -> onUpdateProfile { it.copy(stopOnScreenOff = checked) } },
                )
            }
        }
    }
}

@Composable
private fun StepEditorCard(
    step: ClickStep,
    index: Int,
    totalCount: Int,
    monoStyle: androidx.compose.ui.text.TextStyle,
    onUpdate: ((ClickStep) -> ClickStep) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    var showEditDialog by remember { mutableStateOf(false) }
    val summary = when (val a = step.action) {
        is ClickAction.Tap -> "Tap (${CoordinateMapper.formatPercent(a.xNorm)}, ${CoordinateMapper.formatPercent(a.yNorm)}) • ${a.pressDurationMs}ms"
        is ClickAction.Hold -> "Hold (${CoordinateMapper.formatPercent(a.xNorm)}, ${CoordinateMapper.formatPercent(a.yNorm)}) • ${a.holdDurationMs}ms"
        is ClickAction.Swipe -> "Swipe (${CoordinateMapper.formatPercent(a.startXNorm)},${CoordinateMapper.formatPercent(a.startYNorm)}) → (${CoordinateMapper.formatPercent(a.endXNorm)},${CoordinateMapper.formatPercent(a.endYNorm)}) • ${a.swipeDurationMs}ms"
        is ClickAction.MultiTap -> "Multi-tap (${a.points.size} pts) • ${a.pressDurationMs}ms"
        is ClickAction.GlobalAction -> "Global nav: ${a.type.label}"
        is ClickAction.DelayOnly -> "Wait ${a.waitMs}ms"
    }
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "${index + 1}. ${step.label}", style = MaterialTheme.typography.titleSmall)
                    Text(text = summary, style = monoStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = step.enabled,
                    onCheckedChange = { checked -> onUpdate { it.copy(enabled = checked) } },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = step.delayAfterMs.toString(),
                    onValueChange = { raw ->
                        raw.toLongOrNull()?.coerceAtLeast(15L)?.let { d -> onUpdate { it.copy(delayAfterMs = d) } }
                    },
                    label = { Text(text = "Delay (ms)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = step.repeatCount.toString(),
                    onValueChange = { raw ->
                        raw.toIntOrNull()?.coerceIn(1, 999)?.let { r -> onUpdate { it.copy(repeatCount = r) } }
                    },
                    label = { Text(text = "Repeat") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { showEditDialog = true }) {
                    Text(text = "Edit")
                }
                Row {
                    IconButton(onClick = onMoveUp, enabled = index > 0) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_up), contentDescription = "Move step up")
                    }
                    IconButton(onClick = onMoveDown, enabled = index < totalCount - 1) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_down), contentDescription = "Move step down")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(painter = painterResource(R.drawable.ic_delete), contentDescription = "Delete step")
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        EditStepDialog(
            step = step,
            onDismiss = { showEditDialog = false },
            onSave = { updatedLabel, updatedAction ->
                onUpdate { it.copy(label = updatedLabel, action = updatedAction) }
                showEditDialog = false
            },
        )
    }
}

private enum class StepActionKind(val label: String) {
    TAP("Tap"),
    HOLD("Hold"),
    SWIPE("Swipe"),
    MULTITAP("Multi-tap"),
    GLOBAL("Global"),
    DELAY("Delay"),
}

private fun formatNormPercentInput(value: Float): String =
    String.format(Locale.US, "%.1f", (value.coerceIn(0f, 1f) * 100f))

private fun parsePercentToNorm(raw: String, fallback: Float): Float =
    raw.toFloatOrNull()?.div(100f)?.coerceIn(0f, 1f) ?: fallback

@Composable
private fun EditStepDialog(
    step: ClickStep,
    onDismiss: () -> Unit,
    onSave: (String, ClickAction) -> Unit,
) {
    val initialKind = when (step.action) {
        is ClickAction.Tap -> StepActionKind.TAP
        is ClickAction.Hold -> StepActionKind.HOLD
        is ClickAction.Swipe -> StepActionKind.SWIPE
        is ClickAction.MultiTap -> StepActionKind.MULTITAP
        is ClickAction.GlobalAction -> StepActionKind.GLOBAL
        is ClickAction.DelayOnly -> StepActionKind.DELAY
    }
    val seedX = when (val a = step.action) {
        is ClickAction.Tap -> a.xNorm
        is ClickAction.Hold -> a.xNorm
        is ClickAction.Swipe -> a.startXNorm
        is ClickAction.MultiTap -> a.points.firstOrNull()?.xNorm ?: 0.5f
        else -> 0.5f
    }
    val seedY = when (val a = step.action) {
        is ClickAction.Tap -> a.yNorm
        is ClickAction.Hold -> a.yNorm
        is ClickAction.Swipe -> a.startYNorm
        is ClickAction.MultiTap -> a.points.firstOrNull()?.yNorm ?: 0.5f
        else -> 0.5f
    }

    var labelText by remember { mutableStateOf(step.label) }
    var kind by remember { mutableStateOf(initialKind) }
    var xText by remember { mutableStateOf(formatNormPercentInput(seedX)) }
    var yText by remember { mutableStateOf(formatNormPercentInput(seedY)) }
    var endXText by remember {
        mutableStateOf(
            formatNormPercentInput((step.action as? ClickAction.Swipe)?.endXNorm ?: seedX),
        )
    }
    var endYText by remember {
        mutableStateOf(
            formatNormPercentInput((step.action as? ClickAction.Swipe)?.endYNorm ?: (seedY - 0.25f).coerceIn(0f, 1f)),
        )
    }
    var pressDurationText by remember {
        mutableStateOf(
            when (val a = step.action) {
                is ClickAction.Tap -> a.pressDurationMs.toString()
                is ClickAction.MultiTap -> a.pressDurationMs.toString()
                else -> "35"
            },
        )
    }
    var holdDurationText by remember {
        mutableStateOf(((step.action as? ClickAction.Hold)?.holdDurationMs ?: 600L).toString())
    }
    var swipeDurationText by remember {
        mutableStateOf(((step.action as? ClickAction.Swipe)?.swipeDurationMs ?: 280L).toString())
    }
    var waitDurationText by remember {
        mutableStateOf(((step.action as? ClickAction.DelayOnly)?.waitMs ?: 500L).toString())
    }
    var globalAction by remember {
        mutableStateOf((step.action as? ClickAction.GlobalAction)?.type ?: GlobalNavAction.BACK)
    }
    var multiPoints by remember {
        mutableStateOf(
            (step.action as? ClickAction.MultiTap)?.points?.map {
                formatNormPercentInput(it.xNorm) to formatNormPercentInput(it.yNorm)
            } ?: listOf(
                formatNormPercentInput((seedX - 0.15f).coerceIn(0f, 1f)) to formatNormPercentInput(seedY),
                formatNormPercentInput((seedX + 0.15f).coerceIn(0f, 1f)) to formatNormPercentInput(seedY),
            ),
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Edit step") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text(text = "Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(text = "Action type", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StepActionKind.entries.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = { kind = option },
                            label = { Text(text = option.label) },
                        )
                    }
                }

                when (kind) {
                    StepActionKind.TAP -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = xText,
                                onValueChange = { xText = it },
                                label = { Text(text = "X (%)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = yText,
                                onValueChange = { yText = it },
                                label = { Text(text = "Y (%)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = pressDurationText,
                            onValueChange = { pressDurationText = it },
                            label = { Text(text = "Press duration (ms)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    StepActionKind.HOLD -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = xText,
                                onValueChange = { xText = it },
                                label = { Text(text = "X (%)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = yText,
                                onValueChange = { yText = it },
                                label = { Text(text = "Y (%)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = holdDurationText,
                            onValueChange = { holdDurationText = it },
                            label = { Text(text = "Hold duration (ms)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    StepActionKind.SWIPE -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = xText,
                                onValueChange = { xText = it },
                                label = { Text(text = "Start X (%)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = yText,
                                onValueChange = { yText = it },
                                label = { Text(text = "Start Y (%)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = endXText,
                                onValueChange = { endXText = it },
                                label = { Text(text = "End X (%)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = endYText,
                                onValueChange = { endYText = it },
                                label = { Text(text = "End Y (%)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = swipeDurationText,
                            onValueChange = { swipeDurationText = it },
                            label = { Text(text = "Swipe duration (ms)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    StepActionKind.MULTITAP -> {
                        OutlinedTextField(
                            value = pressDurationText,
                            onValueChange = { pressDurationText = it },
                            label = { Text(text = "Press duration (ms)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        multiPoints.forEachIndexed { idx, (px, py) ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = px,
                                    onValueChange = { newX ->
                                        multiPoints = multiPoints.mapIndexed { i, pair ->
                                            if (i == idx) newX to pair.second else pair
                                        }
                                    },
                                    label = { Text(text = "P${idx + 1} X%") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = py,
                                    onValueChange = { newY ->
                                        multiPoints = multiPoints.mapIndexed { i, pair ->
                                            if (i == idx) pair.first to newY else pair
                                        }
                                    },
                                    label = { Text(text = "P${idx + 1} Y%") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                if (multiPoints.size > 1) {
                                    IconButton(
                                        onClick = {
                                            multiPoints = multiPoints.filterIndexed { i, _ -> i != idx }
                                        },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_close),
                                            contentDescription = "Remove point ${idx + 1}",
                                        )
                                    }
                                }
                            }
                        }
                        if (multiPoints.size < 6) {
                            OutlinedButton(
                                onClick = {
                                    multiPoints = multiPoints + ("50.0" to "50.0")
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(text = "+ Add point")
                            }
                        }
                    }
                    StepActionKind.GLOBAL -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlobalNavAction.entries.forEach { nav ->
                                FilterChip(
                                    selected = globalAction == nav,
                                    onClick = { globalAction = nav },
                                    label = { Text(text = nav.label) },
                                )
                            }
                        }
                    }
                    StepActionKind.DELAY -> {
                        OutlinedTextField(
                            value = waitDurationText,
                            onValueChange = { waitDurationText = it },
                            label = { Text(text = "Wait duration (ms)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val safeLabel = labelText.trim().ifEmpty { step.label }
                    val updatedAction: ClickAction = when (kind) {
                        StepActionKind.TAP -> ClickAction.Tap(
                            xNorm = parsePercentToNorm(xText, seedX),
                            yNorm = parsePercentToNorm(yText, seedY),
                            pressDurationMs = (pressDurationText.toLongOrNull() ?: 35L).coerceAtLeast(10L),
                        )
                        StepActionKind.HOLD -> ClickAction.Hold(
                            xNorm = parsePercentToNorm(xText, seedX),
                            yNorm = parsePercentToNorm(yText, seedY),
                            holdDurationMs = (holdDurationText.toLongOrNull() ?: 600L).coerceAtLeast(100L),
                        )
                        StepActionKind.SWIPE -> ClickAction.Swipe(
                            startXNorm = parsePercentToNorm(xText, seedX),
                            startYNorm = parsePercentToNorm(yText, seedY),
                            endXNorm = parsePercentToNorm(endXText, seedX),
                            endYNorm = parsePercentToNorm(endYText, (seedY - 0.25f).coerceIn(0f, 1f)),
                            swipeDurationMs = (swipeDurationText.toLongOrNull() ?: 280L).coerceAtLeast(50L),
                        )
                        StepActionKind.MULTITAP -> ClickAction.MultiTap(
                            points = multiPoints.take(6).map { (px, py) ->
                                NormalizedPoint(
                                    xNorm = parsePercentToNorm(px, 0.5f),
                                    yNorm = parsePercentToNorm(py, 0.5f),
                                )
                            }.ifEmpty { listOf(NormalizedPoint(0.5f, 0.5f)) },
                            pressDurationMs = (pressDurationText.toLongOrNull() ?: 40L).coerceAtLeast(10L),
                        )
                        StepActionKind.GLOBAL -> ClickAction.GlobalAction(type = globalAction)
                        StepActionKind.DELAY -> ClickAction.DelayOnly(
                            waitMs = (waitDurationText.toLongOrNull() ?: 500L).coerceAtLeast(15L),
                        )
                    }
                    onSave(safeLabel, updatedAction)
                },
            ) {
                Text(text = "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}
