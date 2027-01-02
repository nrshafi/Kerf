package io.github.nrshafi.kerf.tools.autoclicker.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import io.github.nrshafi.kerf.core.plugin.VolumeKeyHandler
import io.github.nrshafi.kerf.core.shizuku.ShizukuState
import io.github.nrshafi.kerf.tools.autoclicker.domain.AutoClickerTemplates
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickMode
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickProfile
import io.github.nrshafi.kerf.tools.autoclicker.domain.ClickStep
import io.github.nrshafi.kerf.tools.autoclicker.domain.GlobalNavAction
import io.github.nrshafi.kerf.tools.autoclicker.domain.HumanizationConfig
import io.github.nrshafi.kerf.tools.autoclicker.domain.NormalizedPoint
import io.github.nrshafi.kerf.tools.autoclicker.domain.StopCondition
import io.github.nrshafi.kerf.tools.autoclicker.engine.ClickRateMath
import io.github.nrshafi.kerf.tools.autoclicker.engine.CoordinateMapper
import io.github.nrshafi.kerf.tools.autoclicker.engine.IntervalUnit
import io.github.nrshafi.kerf.tools.autoclicker.service.ExecutionMode
import io.github.nrshafi.kerf.tools.autoclicker.tile.KerfAutoClickerTileService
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
    onCreateFromTemplate: (String) -> Unit,
    onOpenEditor: (String) -> Unit,
    onCloseEditor: () -> Unit,
    onSelectStep: (String?) -> Unit,
    onSetTargetApp: (String?) -> Unit,
    onLoadInstalledApps: () -> Unit,
    onDuplicateProfile: (ClickProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onUpdateProfile: ((ClickProfile) -> ClickProfile) -> Unit,
    onAddStep: (String) -> Unit,
    onAddStepAt: (String, Float, Float) -> Unit,
    onUpdateStep: (String, (ClickStep) -> ClickStep) -> Unit,
    onUpdateStepHandle: (String, CanvasHandleKind, Int, Float, Float) -> Unit,
    onNudgeSelectedStep: (Float, Float) -> Unit,
    onMoveStep: (String, Int) -> Unit,
    onDeleteStep: (String) -> Unit,
    onUpdateHumanization: ((HumanizationConfig) -> HumanizationConfig) -> Unit,
    onSetStopCondition: (StopCondition) -> Unit,
    onCaptureBackdrop: () -> Unit,
    onImportBackdrop: (String) -> Unit,
    onClearBackdrop: () -> Unit,
    onExportProfile: (ClickProfile, String) -> Unit,
    onImportProfile: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val volumeKeyRegistry = LocalVolumeKeyRegistry.current
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingExportProfile by remember { mutableStateOf<ClickProfile?>(null) }

    val appLabelMap = remember(state.installedApps) {
        state.installedApps.associate { it.packageName to it.label }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(volumeKeyRegistry, state.runtime.isActive) {
        val registry = volumeKeyRegistry
        val handler = VolumeKeyHandler { dir ->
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

    val backdropPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { onImportBackdrop(it.toString()) } }

    val editing = state.editingProfile
    if (editing != null) {
        BackHandler { onCloseEditor() }
        VisualProfileEditorScreen(
            profile = editing,
            selectedStep = state.selectedStep,
            backdropBitmap = state.backdropBitmap,
            backdropCapturingSeconds = state.backdropCapturingSeconds,
            displayWidthPx = state.displayWidthPx,
            displayHeightPx = state.displayHeightPx,
            installedApps = state.installedApps,
            appsLoading = state.appsLoading,
            appLabelMap = appLabelMap,
            shizukuReady = state.shizukuReady,
            shizukuStatusLabel = state.shizukuStatusLabel,
            isActive = state.runtime.isActive && state.runtime.activeProfileId == editing.id,
            snackbarHostState = snackbarHostState,
            onBack = onCloseEditor,
            onStartProfile = { onStartProfile(editing.id) },
            onStopExecution = onStopExecution,
            onSelectStep = onSelectStep,
            onSetTargetApp = onSetTargetApp,
            onLoadInstalledApps = onLoadInstalledApps,
            onCaptureBackdrop = onCaptureBackdrop,
            onPickBackdropFromGallery = { backdropPickerLauncher.launch(arrayOf("image/*")) },
            onClearBackdrop = onClearBackdrop,
            onExport = {
                pendingExportProfile = editing
                val slug = editing.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "profile" }
                exportLauncher.launch("kerf_autoclicker_$slug.json")
            },
            onUpdateProfile = onUpdateProfile,
            onAddStep = onAddStep,
            onAddStepAt = onAddStepAt,
            onUpdateStep = onUpdateStep,
            onUpdateStepHandle = onUpdateStepHandle,
            onNudgeSelectedStep = onNudgeSelectedStep,
            onMoveStep = onMoveStep,
            onDeleteStep = onDeleteStep,
            onUpdateHumanization = onUpdateHumanization,
            onSetStopCondition = onSetStopCondition,
            onPinQsTile = { requestPinAutoClickerTile(context, onShowMessage) },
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
                if (state.shizukuReady) {
                    ShizukuReadyBanner(
                        statusLabel = state.shizukuStatusLabel,
                        showAddTile = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                        onAddTile = { requestPinAutoClickerTile(context, onShowMessage) },
                        onRefresh = onResume,
                    )
                } else {
                    ShizukuSetupGuideCard(
                        shizukuState = state.shizukuState,
                        onRefresh = onResume,
                        onRequestPermission = onRequestShizukuPermission,
                        onOpenShizuku = onOpenShizukuApp,
                    )
                }
            }

            if (state.runtime.isActive) {
                val activeName = state.profiles.firstOrNull { it.id == state.runtime.activeProfileId }?.name ?: "Active profile"
                item {
                    ActiveRunHudCard(
                        profileName = activeName,
                        runtime = state.runtime,
                        onTogglePlayPause = onTogglePlayPause,
                        onStopExecution = onStopExecution,
                    )
                }
            }

            state.runtime.lastStopReason?.let { reason ->
                if (!state.runtime.isActive) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            MetricChip(text = "Last stop: ${reason.label}")
                            if (state.runtime.orientationWarning) {
                                MetricChip(
                                    text = "Orientation changed",
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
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
                        Text(text = "Quick tap")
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Quick-start templates",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(AutoClickerTemplates.all, key = { it.id }) { tpl ->
                            OutlinedCard(
                                modifier = Modifier
                                    .width(172.dp)
                                    .clickable { onCreateFromTemplate(tpl.id) },
                                shape = MaterialTheme.shapes.medium,
                                colors = CardDefaults.outlinedCardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                ),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    MetricChip(
                                        text = tpl.badge,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        text = tpl.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = tpl.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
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
                val pace = remember(profile) { ClickRateMath.summarizeProfile(profile) }
                val targetLabel = profile.targetPackageName?.let { pkg -> appLabelMap[pkg] ?: pkg }

                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenEditor(profile.id) },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(
                        if (isActive) 2.dp else 1.dp,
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
                                    text = "${profile.steps.size} step(s) • ${profile.startDelaySeconds}s countdown",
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
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            MetricChip(text = ClickRateMath.formatPaceBadge(pace))
                            if (targetLabel != null) {
                                MetricChip(
                                    text = targetLabel,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = { if (isActive) onStopExecution() else onStartProfile(profile.id) },
                                enabled = isActive || state.shizukuReady,
                            ) {
                                Icon(
                                    painter = painterResource(if (isActive) R.drawable.ic_close else R.drawable.ic_play),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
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
private fun ShizukuReadyBanner(
    statusLabel: String,
    showAddTile: Boolean,
    onAddTile: () -> Unit,
    onRefresh: () -> Unit,
) {
    val semantic = LocalKerfColors.current
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = semantic.savingsContainer,
        border = BorderStroke(1.dp, semantic.savings.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = semantic.savings,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelLarge,
                color = semantic.savings,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showAddTile) {
                TextButton(onClick = onAddTile) {
                    Text(text = "Add QS tile")
                }
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = "Refresh Shizuku status",
                    tint = semantic.savings,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ShizukuSetupGuideCard(
    shizukuState: ShizukuState,
    onRefresh: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "Quick setup (Shizuku)", style = MaterialTheme.typography.titleMedium)
                MetricChip(text = shizukuState.shortLabel)
            }
            Text(
                text = "1. Install/open Shizuku\n2. Start it via Wireless Debugging (no PC needed)\n3. Tap Authorize Kerf below",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Zero AccessibilityService, zero screen reading, and zero overlay permissions — so Android never blocks sideloaded installs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (shizukuState) {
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
                    is ShizukuState.Ready -> Unit
                }
            }
        }
    }
}

@Composable
private fun ActiveRunHudCard(
    profileName: String,
    runtime: io.github.nrshafi.kerf.tools.autoclicker.service.AutoClickerRuntimeState,
    onTogglePlayPause: () -> Unit,
    onStopExecution: () -> Unit,
) {
    val mono = LocalKerfTypography.current.monoPath
    val modeLabel = when (runtime.executionMode) {
        ExecutionMode.COUNTDOWN -> "Starting in ${runtime.countdownSeconds}s"
        ExecutionMode.PAUSED -> "Paused"
        ExecutionMode.RUNNING -> "Running"
        ExecutionMode.IDLE -> "Idle"
    }
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = profileName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                MetricChip(
                    text = modeLabel,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(text = "Cycles: ${runtime.completedCycles}", style = mono)
                runtime.remainingMillis?.let { rem ->
                    Text(text = "Left: ${ClickRateMath.formatDelayShort(rem)}", style = mono)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (runtime.executionMode == ExecutionMode.RUNNING || runtime.executionMode == ExecutionMode.PAUSED) {
                    FilledTonalButton(onClick = onTogglePlayPause, modifier = Modifier.weight(1f)) {
                        Icon(
                            painter = painterResource(
                                if (runtime.executionMode == ExecutionMode.PAUSED) R.drawable.ic_play else R.drawable.ic_pause,
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = if (runtime.executionMode == ExecutionMode.PAUSED) "Resume" else "Pause")
                    }
                }
                Button(
                    onClick = onStopExecution,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Stop clicking")
                }
            }
            Text(
                text = "Tip: swipe down Quick Settings and tap the Auto Clicker tile, or lock the screen to stop anytime.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisualProfileEditorScreen(
    profile: ClickProfile,
    selectedStep: ClickStep?,
    backdropBitmap: ImageBitmap?,
    backdropCapturingSeconds: Int?,
    displayWidthPx: Int,
    displayHeightPx: Int,
    installedApps: List<LaunchableAppItem>,
    appsLoading: Boolean,
    appLabelMap: Map<String, String>,
    shizukuReady: Boolean,
    shizukuStatusLabel: String,
    isActive: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onStartProfile: () -> Unit,
    onStopExecution: () -> Unit,
    onSelectStep: (String?) -> Unit,
    onSetTargetApp: (String?) -> Unit,
    onLoadInstalledApps: () -> Unit,
    onCaptureBackdrop: () -> Unit,
    onPickBackdropFromGallery: () -> Unit,
    onClearBackdrop: () -> Unit,
    onExport: () -> Unit,
    onUpdateProfile: ((ClickProfile) -> ClickProfile) -> Unit,
    onAddStep: (String) -> Unit,
    onAddStepAt: (String, Float, Float) -> Unit,
    onUpdateStep: (String, (ClickStep) -> ClickStep) -> Unit,
    onUpdateStepHandle: (String, CanvasHandleKind, Int, Float, Float) -> Unit,
    onNudgeSelectedStep: (Float, Float) -> Unit,
    onMoveStep: (String, Int) -> Unit,
    onDeleteStep: (String) -> Unit,
    onUpdateHumanization: ((HumanizationConfig) -> HumanizationConfig) -> Unit,
    onSetStopCondition: (StopCondition) -> Unit,
    onPinQsTile: () -> Unit,
) {
    var showGrid by remember { mutableStateOf(true) }
    var snapToGrid by remember { mutableStateOf(false) }
    var placeNewTapMode by remember { mutableStateOf(false) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var showTargetAppDialog by remember { mutableStateOf(false) }
    var advancedEditStep by remember { mutableStateOf<ClickStep?>(null) }

    val sortedSteps = remember(profile.steps) { profile.steps.sortedBy { it.order } }
    val paceSummary = remember(profile) { ClickRateMath.summarizeProfile(profile) }
    val targetAppLabel = profile.targetPackageName?.let { pkg -> appLabelMap[pkg] ?: pkg }
        ?: "Any app (manual switch)"

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = profile.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { if (isActive) onStopExecution() else onStartProfile() },
                        enabled = isActive || shizukuReady,
                    ) {
                        Text(text = if (isActive) "Stop" else "Run")
                    }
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onLoadInstalledApps()
                            showTargetAppDialog = true
                        },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Target app (auto-launch)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = targetAppLabel,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = "Choose target app",
                        )
                    }
                }
            }

            item {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text = "Visual target canvas", style = MaterialTheme.typography.titleSmall)
                            MetricChip(text = ClickRateMath.formatPaceBadge(paceSummary))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onCaptureBackdrop,
                                enabled = backdropCapturingSeconds == null,
                            ) {
                                Text(
                                    text = backdropCapturingSeconds?.let { "Capturing ${it}s…" } ?: "Capture app",
                                )
                            }
                            OutlinedButton(onClick = onPickBackdropFromGallery) {
                                Icon(painter = painterResource(R.drawable.ic_image), contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Gallery")
                            }
                            if (backdropBitmap != null) {
                                TextButton(onClick = onClearBackdrop) {
                                    Text(text = "Clear")
                                }
                            }
                        }
                        VisualTargetCanvas(
                            steps = sortedSteps,
                            selectedStepId = selectedStep?.id,
                            humanization = profile.humanization,
                            displayWidthPx = displayWidthPx,
                            displayHeightPx = displayHeightPx,
                            backdropBitmap = backdropBitmap,
                            showGrid = showGrid,
                            snapToGrid = snapToGrid,
                            isPreviewPlaying = isPreviewPlaying,
                            placeNewTapMode = placeNewTapMode,
                            onSelectStep = { id -> onSelectStep(id) },
                            onCommitHandleMove = onUpdateStepHandle,
                            onPlaceNewTap = { nx, ny ->
                                onAddStepAt("TAP", nx, ny)
                                placeNewTapMode = false
                            },
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = showGrid,
                                onClick = { showGrid = !showGrid },
                                label = { Text(text = "Grid") },
                            )
                            FilterChip(
                                selected = snapToGrid,
                                onClick = { snapToGrid = !snapToGrid },
                                label = { Text(text = "Snap 5%") },
                            )
                            FilterChip(
                                selected = placeNewTapMode,
                                onClick = { placeNewTapMode = !placeNewTapMode },
                                label = { Text(text = if (placeNewTapMode) "Tap canvas to add" else "Tap to add") },
                            )
                            FilterChip(
                                selected = isPreviewPlaying,
                                onClick = { isPreviewPlaying = !isPreviewPlaying },
                                label = { Text(text = if (isPreviewPlaying) "Stop preview" else "Preview") },
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Steps (${sortedSteps.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        sortedSteps.forEachIndexed { idx, step ->
                            FilterChip(
                                selected = selectedStep?.id == step.id,
                                onClick = { onSelectStep(step.id) },
                                label = {
                                    Text(
                                        text = "${idx + 1}. ${step.label}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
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

            if (selectedStep != null) {
                item(key = "inspector_${selectedStep.id}") {
                    SelectedStepInspectorCard(
                        step = selectedStep,
                        index = sortedSteps.indexOfFirst { it.id == selectedStep.id }.coerceAtLeast(0),
                        totalCount = sortedSteps.size,
                        displayWidthPx = displayWidthPx,
                        displayHeightPx = displayHeightPx,
                        hasSub50msWarning = paceSummary.hasSub50msWarning,
                        onUpdate = { transform -> onUpdateStep(selectedStep.id, transform) },
                        onNudge = onNudgeSelectedStep,
                        onMoveUp = { onMoveStep(selectedStep.id, -1) },
                        onMoveDown = { onMoveStep(selectedStep.id, 1) },
                        onDelete = { onDeleteStep(selectedStep.id) },
                        onOpenAdvanced = { advancedEditStep = selectedStep },
                    )
                }
            }

            item {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(text = "Run & safety", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = profile.name,
                            onValueChange = { name -> onUpdateProfile { it.copy(name = name) } },
                            label = { Text(text = "Profile name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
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
                        StopConditionSection(profile = profile, onSetStopCondition = onSetStopCondition)
                        HumanizationSection(
                            config = profile.humanization,
                            onUpdateHumanization = onUpdateHumanization,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = "Volume Down stop (inside Kerf)", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = profile.volumeKeyStopEnabled,
                                onCheckedChange = { checked -> onUpdateProfile { it.copy(volumeKeyStopEnabled = checked) } },
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(text = "Stop on screen off", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = profile.stopOnScreenOff,
                                onCheckedChange = { checked -> onUpdateProfile { it.copy(stopOnScreenOff = checked) } },
                            )
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            OutlinedButton(
                                onClick = onPinQsTile,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(text = "Add Quick Settings stop tile")
                            }
                        }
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
                    }
                }
            }
        }
    }

    if (showTargetAppDialog) {
        TargetAppPickerDialog(
            apps = installedApps,
            loading = appsLoading,
            selectedPackage = profile.targetPackageName,
            onSelect = { pkg ->
                onSetTargetApp(pkg)
                showTargetAppDialog = false
            },
            onDismiss = { showTargetAppDialog = false },
        )
    }

    advancedEditStep?.let { stepToEdit ->
        EditStepDialog(
            step = stepToEdit,
            onDismiss = { advancedEditStep = null },
            onSave = { updatedLabel, updatedAction ->
                onUpdateStep(stepToEdit.id) { it.copy(label = updatedLabel, action = updatedAction) }
                advancedEditStep = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectedStepInspectorCard(
    step: ClickStep,
    index: Int,
    totalCount: Int,
    displayWidthPx: Int,
    displayHeightPx: Int,
    hasSub50msWarning: Boolean,
    onUpdate: ((ClickStep) -> ClickStep) -> Unit,
    onNudge: (Float, Float) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onOpenAdvanced: () -> Unit,
) {
    val mono = LocalKerfTypography.current.monoPath
    val semantic = LocalKerfColors.current
    var unit by remember(step.id) { mutableStateOf(ClickRateMath.bestUnitFor(step.delayAfterMs)) }
    var intervalInput by remember(step.id, unit) {
        mutableStateOf(ClickRateMath.toUnitInput(step.delayAfterMs, unit))
    }
    var fineNudge by remember { mutableStateOf(false) }
    var showExactCoords by remember { mutableStateOf(false) }

    LaunchedEffect(step.delayAfterMs, unit) {
        val currentParsed = ClickRateMath.fromUnitInput(intervalInput, unit, minMs = 0L)
        if (currentParsed != step.delayAfterMs) {
            intervalInput = ClickRateMath.toUnitInput(step.delayAfterMs, unit)
        }
    }

    val isPositional = step.action !is ClickAction.GlobalAction && step.action !is ClickAction.DelayOnly
    val nudgeAmount = if (fineNudge) 0.005f else 0.01f
    val summary = when (val a = step.action) {
        is ClickAction.Tap -> {
            val px = (a.xNorm * displayWidthPx).roundToInt()
            val py = (a.yNorm * displayHeightPx).roundToInt()
            "Tap ($px, $py px • ${CoordinateMapper.formatPercent(a.xNorm)}, ${CoordinateMapper.formatPercent(a.yNorm)})"
        }
        is ClickAction.Hold -> "Hold (${CoordinateMapper.formatPercent(a.xNorm)}, ${CoordinateMapper.formatPercent(a.yNorm)}) • ${a.holdDurationMs}ms"
        is ClickAction.Swipe -> "Swipe (${CoordinateMapper.formatPercent(a.startXNorm)},${CoordinateMapper.formatPercent(a.startYNorm)}) → (${CoordinateMapper.formatPercent(a.endXNorm)},${CoordinateMapper.formatPercent(a.endYNorm)}) • ${a.swipeDurationMs}ms"
        is ClickAction.MultiTap -> "Multi-tap (${a.points.size} pts) • ${a.pressDurationMs}ms"
        is ClickAction.GlobalAction -> "Global key: ${a.type.label}"
        is ClickAction.DelayOnly -> "Wait ${ClickRateMath.formatDelayShort(a.waitMs)}"
    }

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = "Step ${index + 1}: ${step.label}", style = MaterialTheme.typography.titleSmall)
                    Text(text = summary, style = mono, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = step.enabled,
                    onCheckedChange = { checked -> onUpdate { it.copy(enabled = checked) } },
                )
            }

            if (isPositional) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(text = "Nudge", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(50.dp))
                    IconButton(onClick = { onNudge(-nudgeAmount, 0f) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_up),
                            contentDescription = "Nudge left",
                            modifier = Modifier.rotate(-90f),
                        )
                    }
                    IconButton(onClick = { onNudge(0f, -nudgeAmount) }) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_up), contentDescription = "Nudge up")
                    }
                    IconButton(onClick = { onNudge(0f, nudgeAmount) }) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_down), contentDescription = "Nudge down")
                    }
                    IconButton(onClick = { onNudge(nudgeAmount, 0f) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_up),
                            contentDescription = "Nudge right",
                            modifier = Modifier.rotate(90f),
                        )
                    }
                    FilterChip(
                        selected = fineNudge,
                        onClick = { fineNudge = !fineNudge },
                        label = { Text(text = if (fineNudge) "0.5%" else "1%") },
                    )
                }
            }

            Text(text = "Wait after step", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ClickRateMath.speedPresets.forEach { preset ->
                    FilterChip(
                        selected = step.delayAfterMs == preset.delayMs,
                        onClick = {
                            onUpdate { it.copy(delayAfterMs = preset.delayMs) }
                            val best = ClickRateMath.bestUnitFor(preset.delayMs)
                            unit = best
                            intervalInput = ClickRateMath.toUnitInput(preset.delayMs, best)
                        },
                        label = { Text(text = preset.label) },
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = intervalInput,
                    onValueChange = { raw ->
                        intervalInput = raw
                        ClickRateMath.fromUnitInput(raw, unit)?.let { ms ->
                            onUpdate { it.copy(delayAfterMs = ms) }
                        }
                    },
                    label = { Text(text = "Interval (${unit.label})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IntervalUnit.entries.forEach { candidate ->
                        FilterChip(
                            selected = unit == candidate,
                            onClick = {
                                unit = candidate
                                intervalInput = ClickRateMath.toUnitInput(step.delayAfterMs, candidate)
                            },
                            label = { Text(text = candidate.label) },
                        )
                    }
                }
            }

            val maxSliderMs = if (unit == IntervalUnit.MS) 2_000f else if (unit == IntervalUnit.SECONDS) 30_000f else 300_000f
            val delaySliderState = rememberSliderState(
                value = step.delayAfterMs.toFloat().coerceIn(15f, maxSliderMs),
                trackRange = 15f..maxSliderMs,
            )
            LaunchedEffect(step.delayAfterMs, maxSliderMs) {
                val target = step.delayAfterMs.toFloat().coerceIn(15f, maxSliderMs)
                if (kotlin.math.abs(delaySliderState.value - target) > 1f) {
                    delaySliderState.value = target
                }
            }
            Slider(
                state = delaySliderState,
                onValueChange = { v ->
                    delaySliderState.value = v
                    onUpdate { it.copy(delayAfterMs = v.roundToInt().toLong().coerceAtLeast(15L)) }
                },
            )

            if (hasSub50msWarning && step.action !is ClickAction.DelayOnly && step.delayAfterMs < ClickRateMath.SHELL_OVERHEAD_THRESHOLD_MS) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = semantic.treemapAudioContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Below 50 ms, Shizuku shell input (~25–60 ms/cmd) limits real tap rate to ~15–25 taps/sec.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.treemapAudioContent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = "Repeat per cycle", style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onUpdate { it.copy(repeatCount = (it.repeatCount - 1).coerceAtLeast(1)) } },
                        enabled = step.repeatCount > 1,
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_remove), contentDescription = "Decrease repeat")
                    }
                    Text(text = "${step.repeatCount}×", style = mono)
                    IconButton(
                        onClick = { onUpdate { it.copy(repeatCount = (it.repeatCount + 1).coerceAtMost(999)) } },
                    ) {
                        Icon(painter = painterResource(R.drawable.ic_add), contentDescription = "Increase repeat")
                    }
                }
            }

            if (step.action is ClickAction.Tap || step.action is ClickAction.Hold) {
                TextButton(onClick = { showExactCoords = !showExactCoords }) {
                    Text(text = if (showExactCoords) "Hide exact % coordinates" else "Exact % coordinates")
                }
                if (showExactCoords) {
                    val curX = if (step.action is ClickAction.Tap) step.action.xNorm else (step.action as ClickAction.Hold).xNorm
                    val curY = if (step.action is ClickAction.Tap) step.action.yNorm else (step.action as ClickAction.Hold).yNorm
                    var xStr by remember(step.id, curX) { mutableStateOf(formatNormPercentInput(curX)) }
                    var yStr by remember(step.id, curY) { mutableStateOf(formatNormPercentInput(curY)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = xStr,
                            onValueChange = { raw ->
                                xStr = raw
                                val nx = parsePercentToNorm(raw, curX)
                                onUpdate { s ->
                                    when (val a = s.action) {
                                        is ClickAction.Tap -> s.copy(action = a.copy(xNorm = nx))
                                        is ClickAction.Hold -> s.copy(action = a.copy(xNorm = nx))
                                        else -> s
                                    }
                                }
                            },
                            label = { Text(text = "X (%)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = yStr,
                            onValueChange = { raw ->
                                yStr = raw
                                val ny = parsePercentToNorm(raw, curY)
                                onUpdate { s ->
                                    when (val a = s.action) {
                                        is ClickAction.Tap -> s.copy(action = a.copy(yNorm = ny))
                                        is ClickAction.Hold -> s.copy(action = a.copy(yNorm = ny))
                                        else -> s
                                    }
                                }
                            },
                            label = { Text(text = "Y (%)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onOpenAdvanced) {
                    Text(text = "Advanced")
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
}

@Composable
private fun StopConditionSection(
    profile: ClickProfile,
    onSetStopCondition: (StopCondition) -> Unit,
) {
    val isInf = profile.stopCondition is StopCondition.Infinite
    val isCycles = profile.stopCondition is StopCondition.Cycles
    val isDur = profile.stopCondition is StopCondition.Duration
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = "Stop condition", style = MaterialTheme.typography.labelLarge)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HumanizationSection(
    config: HumanizationConfig,
    onUpdateHumanization: ((HumanizationConfig) -> HumanizationConfig) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "Humanization", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ClickRateMath.humanizationPresets.forEach { preset ->
                FilterChip(
                    selected = config == preset.config,
                    onClick = { onUpdateHumanization { preset.config } },
                    label = { Text(text = preset.label) },
                )
            }
        }
        Text(text = "Delay jitter: ±${config.delayJitterPercent}%", style = MaterialTheme.typography.bodySmall)
        val jitterSlider = rememberSliderState(value = config.delayJitterPercent.toFloat(), trackRange = 0f..40f)
        LaunchedEffect(config.delayJitterPercent) {
            if (jitterSlider.value.roundToInt() != config.delayJitterPercent) jitterSlider.value = config.delayJitterPercent.toFloat()
        }
        Slider(
            state = jitterSlider,
            onValueChange = { v ->
                jitterSlider.value = v
                onUpdateHumanization { it.copy(delayJitterPercent = v.roundToInt()) }
            },
        )

        Text(text = "Position scatter: ±${config.positionScatterPx} px (previewed on canvas)", style = MaterialTheme.typography.bodySmall)
        val scatterSlider = rememberSliderState(value = config.positionScatterPx.toFloat(), trackRange = 0f..30f)
        LaunchedEffect(config.positionScatterPx) {
            if (scatterSlider.value.roundToInt() != config.positionScatterPx) scatterSlider.value = config.positionScatterPx.toFloat()
        }
        Slider(
            state = scatterSlider,
            onValueChange = { v ->
                scatterSlider.value = v
                onUpdateHumanization { it.copy(positionScatterPx = v.roundToInt()) }
            },
        )

        Text(text = "Duration variance: ±${config.durationVarianceMs} ms", style = MaterialTheme.typography.bodySmall)
        val durSlider = rememberSliderState(value = config.durationVarianceMs.toFloat(), trackRange = 0f..40f)
        LaunchedEffect(config.durationVarianceMs) {
            if (durSlider.value.roundToInt() != config.durationVarianceMs) durSlider.value = config.durationVarianceMs.toFloat()
        }
        Slider(
            state = durSlider,
            onValueChange = { v ->
                durSlider.value = v
                onUpdateHumanization { it.copy(durationVarianceMs = v.roundToInt()) }
            },
        )
    }
}

@Composable
private fun TargetAppPickerDialog(
    apps: List<LaunchableAppItem>,
    loading: Boolean,
    selectedPackage: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) apps
        else apps.filter { it.label.lowercase(Locale.US).contains(q) || it.packageName.lowercase(Locale.US).contains(q) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Choose target app") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(text = "Search apps…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (selectedPackage == null) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(null) },
                        ) {
                            Text(
                                text = "None (manual switch)",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    if (loading && apps.isEmpty()) {
                        item {
                            Text(
                                text = "Loading apps…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                    items(filtered, key = { it.packageName }) { app ->
                        val isSelected = selectedPackage == app.packageName
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(app.packageName) },
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = app.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = app.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Close")
            }
        },
    )
}

private fun requestPinAutoClickerTile(
    context: Context,
    onResult: (String) -> Unit,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        onResult("Drag Auto Clicker from Quick Settings edit shade")
        return
    }
    val statusBar = context.getSystemService(StatusBarManager::class.java)
    if (statusBar == null) {
        onResult("Quick Settings manager unavailable")
        return
    }
    try {
        statusBar.requestAddTileService(
            ComponentName(context, KerfAutoClickerTileService::class.java),
            context.getString(R.string.tile_autoclicker),
            Icon.createWithResource(context, R.drawable.ic_autoclicker),
            context.mainExecutor,
        ) { resultCode ->
            val msg = when (resultCode) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Added Auto Clicker to Quick Settings"
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Auto Clicker tile is already in Quick Settings"
                else -> "Tile not added"
            }
            onResult(msg)
        }
    } catch (_: RuntimeException) {
        onResult("Could not open Quick Settings tile prompt")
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
