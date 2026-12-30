package io.github.nrshafi.kerf.tools.counter.ui

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.plugin.LocalVolumeKeyRegistry
import io.github.nrshafi.kerf.core.plugin.VolumeKeyDirection
import io.github.nrshafi.kerf.core.plugin.VolumeKeyHandler
import io.github.nrshafi.kerf.tools.counter.domain.CounterEngine
import io.github.nrshafi.kerf.tools.counter.domain.CounterImportMode
import io.github.nrshafi.kerf.tools.counter.domain.CounterItem
import io.github.nrshafi.kerf.tools.counter.domain.CounterStats
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CounterScreen(
    state: CounterUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onModeChange: (CounterViewMode) -> Unit,
    onSelectTag: (String?) -> Unit,
    onToggleBoardColumns: () -> Unit,
    onSelectCounterForFocus: (String) -> Unit,
    onSelectActiveCounter: (String) -> Unit,
    onStepCounter: (String, Long) -> Unit,
    onStepActiveBySign: (Int) -> Unit,
    onToggleLock: (String) -> Unit,
    onResetCounter: (String) -> Unit,
    onUndoSnackbarAction: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onMoveCounter: (String, Int) -> Unit,
    onOpenNewDialog: () -> Unit,
    onOpenEditDialog: (CounterItem) -> Unit,
    onUpdateDraft: ((CounterEditDraft) -> CounterEditDraft) -> Unit,
    onDismissEditDialog: () -> Unit,
    onSaveEditDialog: () -> Unit,
    onDuplicateCounter: (CounterItem) -> Unit,
    onDeleteCounter: (String) -> Unit,
    onToggleVolumeKeys: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onSetImmersiveTapMode: (Boolean) -> Unit,
    onSetShowDetailSheet: (Boolean) -> Unit,
    onSetShow30DayChart: (Boolean) -> Unit,
    onComputeStats: (CounterItem) -> CounterStats,
    onExportToUri: (String, CounterImportFormat) -> Unit,
    onImportFromUri: (String) -> Unit,
    onDismissPendingImport: () -> Unit,
    onApplyPendingImport: (CounterImportMode) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val volumeKeyRegistry = LocalVolumeKeyRegistry.current
    var showOverflowMenu by remember { mutableStateOf(false) }

    val latestVolumeStep by rememberUpdatedState(onStepActiveBySign)
    val latestVolumeEnabled by rememberUpdatedState(state.volumeKeysEnabled)
    val latestHasActive by rememberUpdatedState(state.activeCounter != null)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Intercept hardware volume keys strictly while Counter is active and opted in.
    DisposableEffect(volumeKeyRegistry, state.volumeKeysEnabled) {
        val handler = VolumeKeyHandler { direction ->
            if (latestVolumeEnabled && latestHasActive) {
                latestVolumeStep(if (direction == VolumeKeyDirection.UP) 1 else -1)
                true
            } else {
                false
            }
        }
        if (state.volumeKeysEnabled) {
            volumeKeyRegistry?.register(handler)
        }
        onDispose { volumeKeyRegistry?.unregister(handler) }
    }

    // Keep-screen-on flag scoped cleanly to Counter screen lifecycle.
    DisposableEffect(context, state.keepScreenOn, state.mode) {
        val activity = context as? Activity
        val window = activity?.window
        val apply = state.keepScreenOn && state.mode == CounterViewMode.FOCUS
        if (apply) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (apply) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    LaunchedEffect(state.statusMessage, state.snackbarActionLabel) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        val actionLabel = state.snackbarActionLabel
        val res = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = actionLabel,
            duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        if (res == SnackbarResult.ActionPerformed) {
            onUndoSnackbarAction()
        }
        onStatusMessageShown()
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let { onExportToUri(it.toString(), CounterImportFormat.JSON) } }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> uri?.let { onExportToUri(it.toString(), CounterImportFormat.CSV) } }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { onImportFromUri(it.toString()) } }

    val activeForImmersive = state.activeCounter
    if (state.immersiveTapMode && state.mode == CounterViewMode.FOCUS && activeForImmersive != null) {
        BackHandler { onSetImmersiveTapMode(false) }
        ImmersiveTapOverlay(
            item = activeForImmersive,
            onStep = { delta -> onStepCounter(activeForImmersive.id, delta) },
            onExit = { onSetImmersiveTapMode(false) },
        )
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_counter_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenNewDialog) {
                        Icon(painter = painterResource(R.drawable.ic_add), contentDescription = "New counter")
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(painter = painterResource(R.drawable.ic_tune), contentDescription = "Counter options")
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(text = "Import JSON or CSV") },
                                onClick = {
                                    showOverflowMenu = false
                                    importLauncher.launch(arrayOf("application/json", "text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(text = "Export JSON backup") },
                                onClick = {
                                    showOverflowMenu = false
                                    exportJsonLauncher.launch("kerf_counters.json")
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(text = "Export CSV") },
                                onClick = {
                                    showOverflowMenu = false
                                    exportCsvLauncher.launch("kerf_counters.csv")
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(text = if (state.boardTwoColumns) "Use 1-column board" else "Use 2-column board") },
                                onClick = {
                                    showOverflowMenu = false
                                    onToggleBoardColumns()
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                SegmentedButton(
                    selected = state.mode == CounterViewMode.BOARD,
                    onClick = { onModeChange(CounterViewMode.BOARD) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text(text = "Board")
                }
                SegmentedButton(
                    selected = state.mode == CounterViewMode.FOCUS,
                    onClick = { onModeChange(CounterViewMode.FOCUS) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text(text = "Focus")
                }
            }

            if (state.mode == CounterViewMode.BOARD) {
                BoardModeContent(
                    state = state,
                    onSelectTag = onSelectTag,
                    onToggleBoardColumns = onToggleBoardColumns,
                    onSelectCounterForFocus = onSelectCounterForFocus,
                    onStepCounter = onStepCounter,
                    onToggleLock = onToggleLock,
                    onMoveCounter = onMoveCounter,
                    onOpenNewDialog = onOpenNewDialog,
                    onOpenEditDialog = onOpenEditDialog,
                )
            } else {
                FocusModeContent(
                    state = state,
                    onSelectActiveCounter = onSelectActiveCounter,
                    onStepCounter = onStepCounter,
                    onToggleLock = onToggleLock,
                    onResetCounter = onResetCounter,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onToggleVolumeKeys = onToggleVolumeKeys,
                    onToggleHaptics = onToggleHaptics,
                    onToggleKeepScreenOn = onToggleKeepScreenOn,
                    onEnterImmersive = { onSetImmersiveTapMode(true) },
                    onOpenDetailSheet = { onSetShowDetailSheet(true) },
                    onOpenNewDialog = onOpenNewDialog,
                )
            }
        }
    }

    val activeItem = state.activeCounter
    if (state.showDetailSheet && activeItem != null) {
        val stats = remember(activeItem, state.show30DayChart) { onComputeStats(activeItem) }
        CounterDetailSheet(
            item = activeItem,
            stats = stats,
            show30Days = state.show30DayChart,
            canUndo = state.canUndo,
            canRedo = state.canRedo,
            onToggleChartRange = onSetShow30DayChart,
            onEdit = {
                onSetShowDetailSheet(false)
                onOpenEditDialog(activeItem)
            },
            onDuplicate = {
                onSetShowDetailSheet(false)
                onDuplicateCounter(activeItem)
            },
            onReset = { onResetCounter(activeItem.id) },
            onUndo = onUndo,
            onRedo = onRedo,
            onDismiss = { onSetShowDetailSheet(false) },
        )
    }

    val editDraft = state.editDraft
    if (editDraft != null) {
        CounterEditDialog(
            draft = editDraft,
            onUpdate = onUpdateDraft,
            onDismiss = onDismissEditDialog,
            onSave = onSaveEditDialog,
            onDelete = editDraft.id?.let { id ->
                {
                    onDismissEditDialog()
                    onDeleteCounter(id)
                }
            },
        )
    }

    val pendingImport = state.pendingImport
    if (pendingImport != null) {
        AlertDialog(
            onDismissRequest = onDismissPendingImport,
            title = { Text(text = "Import ${pendingImport.format.name} counters") },
            text = {
                Text(
                    text = "Found ${pendingImport.counters.size} counter(s)" +
                        (if (pendingImport.skippedRows > 0) " (${pendingImport.skippedRows} skipped row(s))" else "") +
                        ". Merge with your existing counters or replace them?",
                )
            },
            confirmButton = {
                Button(onClick = { onApplyPendingImport(CounterImportMode.MERGE) }) {
                    Text(text = "Merge")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismissPendingImport) {
                        Text(text = "Cancel")
                    }
                    OutlinedButton(onClick = { onApplyPendingImport(CounterImportMode.REPLACE) }) {
                        Text(text = "Replace")
                    }
                }
            },
        )
    }
}

@Composable
private fun BoardModeContent(
    state: CounterUiState,
    onSelectTag: (String?) -> Unit,
    onToggleBoardColumns: () -> Unit,
    onSelectCounterForFocus: (String) -> Unit,
    onStepCounter: (String, Long) -> Unit,
    onToggleLock: (String) -> Unit,
    onMoveCounter: (String, Int) -> Unit,
    onOpenNewDialog: () -> Unit,
    onOpenEditDialog: (CounterItem) -> Unit,
) {
    val mono = LocalKerfTypography.current.monoMetric
    LazyVerticalGrid(
        columns = GridCells.Fixed(if (state.boardTwoColumns) 2 else 1),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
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
                    Column {
                        Text(
                            text = "Total ${state.totalCount}",
                            style = LocalKerfTypography.current.monoMetricLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${state.filteredCounters.size} active • ${state.goalsReached} goals reached",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onToggleBoardColumns) {
                        Icon(
                            painter = painterResource(if (state.boardTwoColumns) R.drawable.ic_list else R.drawable.ic_grid),
                            contentDescription = if (state.boardTwoColumns) "Switch to list" else "Switch to grid",
                        )
                    }
                }
            }
        }

        if (state.tags.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.selectedTag == null,
                        onClick = { onSelectTag(null) },
                        label = { Text(text = "All (${state.counters.size})") },
                    )
                    state.tags.forEach { tag ->
                        FilterChip(
                            selected = state.selectedTag == tag,
                            onClick = { onSelectTag(tag) },
                            label = { Text(text = tag) },
                        )
                    }
                }
            }
        }

        if (state.filteredCounters.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                KerfEmptyState(
                    title = "No counters yet",
                    description = "Create a tally or habit counter, or import from CSV / JSON.",
                    iconRes = R.drawable.ic_counter,
                    actionLabel = "Create counter",
                    onAction = onOpenNewDialog,
                )
            }
        } else {
            itemsIndexed(
                items = state.filteredCounters,
                key = { _, item -> item.id },
            ) { index, item ->
                val accent = counterAccentFor(item.colorTokenIndex)
                val progress = CounterEngine.goalProgressFraction(item)
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectCounterForFocus(item.id) },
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
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = accent.container,
                                modifier = Modifier.weight(1f, fill = false),
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent.content,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            if (item.locked) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_lock),
                                    contentDescription = "Locked",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        Text(
                            text = item.value.toString(),
                            style = mono.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        if (progress != null && item.goalValue != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.fillMaxWidth().height(5.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            )
                            Text(
                                text = "Goal ${item.value} / ${item.goalValue}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else if (item.tag.isNotBlank()) {
                            MetricChip(text = item.tag)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalIconButton(
                                onClick = { onStepCounter(item.id, -item.step) },
                                enabled = !item.locked,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_remove), contentDescription = "Decrease ${item.name}")
                            }
                            FilledTonalIconButton(
                                onClick = { onStepCounter(item.id, item.step) },
                                enabled = !item.locked,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(painter = painterResource(R.drawable.ic_add), contentDescription = "Increase ${item.name}")
                            }
                        }
                        if (!state.boardTwoColumns) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                IconButton(onClick = { onMoveCounter(item.id, -1) }, enabled = index > 0) {
                                    Icon(painter = painterResource(R.drawable.ic_arrow_up), contentDescription = "Move up")
                                }
                                IconButton(
                                    onClick = { onMoveCounter(item.id, 1) },
                                    enabled = index < state.filteredCounters.lastIndex,
                                ) {
                                    Icon(painter = painterResource(R.drawable.ic_arrow_down), contentDescription = "Move down")
                                }
                                IconButton(onClick = { onToggleLock(item.id) }) {
                                    Icon(
                                        painter = painterResource(if (item.locked) R.drawable.ic_lock else R.drawable.ic_lock_open),
                                        contentDescription = "Toggle lock",
                                    )
                                }
                                IconButton(onClick = { onOpenEditDialog(item) }) {
                                    Icon(painter = painterResource(R.drawable.ic_edit), contentDescription = "Edit counter")
                                }
                            }
                        }
                    }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FocusModeContent(
    state: CounterUiState,
    onSelectActiveCounter: (String) -> Unit,
    onStepCounter: (String, Long) -> Unit,
    onToggleLock: (String) -> Unit,
    onResetCounter: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleVolumeKeys: () -> Unit,
    onToggleHaptics: () -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onEnterImmersive: () -> Unit,
    onOpenDetailSheet: () -> Unit,
    onOpenNewDialog: () -> Unit,
) {
    val active = state.activeCounter
    if (active == null) {
        KerfEmptyState(
            title = "No active counter",
            description = "Add a counter to begin focus counting.",
            iconRes = R.drawable.ic_counter,
            actionLabel = "Create counter",
            onAction = onOpenNewDialog,
        )
        return
    }

    val accent = counterAccentFor(active.colorTokenIndex)
    val progress = CounterEngine.goalProgressFraction(active)
    val nextMilestone = CounterEngine.nextMilestoneValue(active)
    val strokeWidthPx = with(LocalDensity.current) { 10.dp.toPx() }
    val trackStrokePx = with(LocalDensity.current) { 8.dp.toPx() }

    var dragAccumX by remember(active.id) { mutableFloatStateOf(0f) }
    var dragAccumY by remember(active.id) { mutableFloatStateOf(0f) }
    var dragTriggered by remember(active.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.counters.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.counters.forEach { item ->
                    FilterChip(
                        selected = item.id == active.id,
                        onClick = { onSelectActiveCounter(item.id) },
                        label = { Text(text = "${item.name}: ${item.value}") },
                    )
                }
            }
        }

        // Giant tap-and-swipe focus counting zone
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 8.dp)
                .pointerInput(active.id, active.step, active.locked) {
                    detectDragGestures(
                        onDragStart = {
                            dragAccumX = 0f
                            dragAccumY = 0f
                            dragTriggered = false
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            if (dragTriggered) return@detectDragGestures
                            dragAccumX += dragAmount.x
                            dragAccumY += dragAmount.y
                            val threshold = 72f
                            if (abs(dragAccumX) > threshold || abs(dragAccumY) > threshold) {
                                dragTriggered = true
                                val isPositive = if (abs(dragAccumX) >= abs(dragAccumY)) {
                                    dragAccumX > 0f
                                } else {
                                    dragAccumY < 0f
                                }
                                onStepCounter(active.id, if (isPositive) active.step else -active.step)
                            }
                        },
                    )
                }
                .clickable { onStepCounter(active.id, active.step) },
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(16.dp)) {
                if (progress != null) {
                    CircularWavyProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.size(252.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        stroke = Stroke(width = strokeWidthPx, cap = StrokeCap.Round),
                        trackStroke = Stroke(width = trackStrokePx, cap = StrokeCap.Round),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(shape = MaterialTheme.shapes.small, color = accent.container) {
                        Text(
                            text = active.name + (if (active.locked) " (Locked)" else ""),
                            style = MaterialTheme.typography.labelLarge,
                            color = accent.content,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        text = active.value.toString(),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 68.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = LocalKerfTypography.current.monoMetricLarge,
                    )
                    Text(
                        text = "Tap or swipe up/right +${active.step} • down/left −${active.step}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        active.goalValue?.let { goal ->
                            MetricChip(text = "Goal $goal")
                        }
                        if (nextMilestone != null) {
                            MetricChip(text = "Next $nextMilestone")
                        }
                    }
                }
            }
        }

        // Quick-step chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            active.quickSteps.forEach { quick ->
                FilledTonalButton(
                    onClick = { onStepCounter(active.id, quick) },
                    enabled = !active.locked,
                ) {
                    Text(text = "+$quick")
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Explicit - / + buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                onClick = { onStepCounter(active.id, -active.step) },
                enabled = !active.locked,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp),
            ) {
                Icon(painter = painterResource(R.drawable.ic_remove), contentDescription = "Decrease")
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "−${active.step}", style = MaterialTheme.typography.titleMedium)
            }
            Button(
                onClick = { onStepCounter(active.id, active.step) },
                enabled = !active.locked,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp),
            ) {
                Icon(painter = painterResource(R.drawable.ic_add), contentDescription = "Increase")
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "+${active.step}", style = MaterialTheme.typography.titleMedium)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Control bar chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = active.locked,
                onClick = { onToggleLock(active.id) },
                label = { Text(text = if (active.locked) "Locked" else "Lock") },
            )
            FilterChip(
                selected = state.volumeKeysEnabled,
                onClick = onToggleVolumeKeys,
                label = { Text(text = "Volume keys") },
            )
            FilterChip(
                selected = state.hapticsEnabled,
                onClick = onToggleHaptics,
                label = { Text(text = "Haptics") },
            )
            FilterChip(
                selected = state.keepScreenOn,
                onClick = onToggleKeepScreenOn,
                label = { Text(text = "Stay awake") },
            )
            OutlinedButton(onClick = onEnterImmersive) {
                Icon(painter = painterResource(R.drawable.ic_fullscreen), contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "Full tap")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = onUndo, enabled = state.canUndo) {
                    Icon(painter = painterResource(R.drawable.ic_undo), contentDescription = "Undo")
                }
                IconButton(onClick = onRedo, enabled = state.canRedo) {
                    Icon(painter = painterResource(R.drawable.ic_redo), contentDescription = "Redo")
                }
                IconButton(onClick = { onResetCounter(active.id) }) {
                    Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = "Reset counter")
                }
            }
            TextButton(onClick = onOpenDetailSheet) {
                Icon(painter = painterResource(R.drawable.ic_bar_chart), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "History & stats")
            }
        }
    }
}

@Composable
private fun ImmersiveTapOverlay(
    item: CounterItem,
    onStep: (Long) -> Unit,
    onExit: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable { onStep(item.step) },
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
            TextButton(
                onClick = onExit,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 24.dp),
            ) {
                Icon(painter = painterResource(R.drawable.ic_close), contentDescription = "Exit full tap")
                Spacer(modifier = Modifier.width(4.dp))
                Text(text = "Exit")
            }
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(text = item.name, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = item.value.toString(),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 84.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Tap anywhere for +${item.step}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(
                onClick = { onStep(-item.step) },
                enabled = !item.locked,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
            ) {
                Text(text = "−${item.step}")
            }
        }
    }
}
