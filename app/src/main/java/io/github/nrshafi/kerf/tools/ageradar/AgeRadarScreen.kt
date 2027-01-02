package io.github.nrshafi.kerf.tools.ageradar

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.KerfLoadingState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.designsystem.PermissionBannerCard
import io.github.nrshafi.kerf.core.plugin.ToolHandoff
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.FileShareHelper
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper

private val SIZE_PRESETS_MB = listOf(10, 25, 50, 100, 250)
private val AGE_PRESETS_DAYS = listOf(30, 90, 180, 365)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgeRadarScreen(
    state: AgeRadarUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onRescan: () -> Unit,
    onCancelScan: () -> Unit,
    onMinSizeMbChange: (Int) -> Unit,
    onMinAgeDaysChange: (Int) -> Unit,
    onCategoryChange: (AgeRadarCategory) -> Unit,
    onSortChange: (AgeRadarSort) -> Unit,
    onToggleSelection: (String) -> Unit,
    onSelectVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onRequestMoveToTrash: () -> Unit,
    onDismissConfirm: () -> Unit,
    onConfirmMoveToTrash: () -> Unit,
    onOpenTrash: () -> Unit,
    onStatusMessageShown: () -> Unit,
    onHandoff: (ToolHandoff) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var inspectedItem by remember { mutableStateOf<AgedFileItem?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val statusMessage = (state as? AgeRadarUiState.Ready)?.statusMessage
    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            val res = snackbarHostState.showSnackbar(message = statusMessage, actionLabel = "Trash")
            if (res == SnackbarResult.ActionPerformed) onOpenTrash()
            onStatusMessageShown()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_age_radar_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    if (state is AgeRadarUiState.Ready) {
                        IconButton(onClick = onRescan) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = "Rescan",
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (state is AgeRadarUiState.Ready && state.selectedPaths.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${state.selectedPaths.size} selected",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = ByteFormatter.formatDecimal(state.selectedBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = onClearSelection) {
                            Text("Clear")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRequestMoveToTrash,
                            enabled = !state.isMoving,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Text("Move to Trash")
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (state) {
                is AgeRadarUiState.NeedsPermission -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PermissionBannerCard(
                            title = "All files access needed",
                            description = "Grant All files access so Kerf can surface large untouched files across your storage without modifying or uploading anything.",
                            actionLabel = "Grant access",
                            onAction = {
                                try {
                                    context.startActivity(StoragePermissionHelper.buildAllFilesAccessIntent(context))
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Unable to open storage settings", Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    }
                }

                is AgeRadarUiState.Scanning -> {
                    KerfLoadingState(
                        label = "Scanning for large stale files",
                        detail = "${state.scannedFiles} scanned · ${state.matchedFiles} matched",
                        onCancel = onCancelScan,
                    )
                }

                is AgeRadarUiState.Error -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        KerfErrorCard(
                            title = "Scan failed",
                            message = state.message,
                            onRetry = onRescan,
                        )
                    }
                }

                is AgeRadarUiState.Ready -> {
                    val visible = state.visibleItems
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Size ≥",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                SIZE_PRESETS_MB.forEach { sizeMb ->
                                    FilterChip(
                                        selected = state.minSizeMb == sizeMb,
                                        onClick = { onMinSizeMbChange(sizeMb) },
                                        label = { Text("$sizeMb MB") },
                                    )
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Age ≥",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                AGE_PRESETS_DAYS.forEach { days ->
                                    FilterChip(
                                        selected = state.minAgeDays == days,
                                        onClick = { onMinAgeDaysChange(days) },
                                        label = { Text("${days}d") },
                                    )
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AgeRadarCategory.entries.forEach { category ->
                                    FilterChip(
                                        selected = state.categoryFilter == category,
                                        onClick = { onCategoryChange(category) },
                                        label = { Text(category.label) },
                                    )
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    AgeRadarSort.entries.forEach { sortOrder ->
                                        FilterChip(
                                            selected = state.sort == sortOrder,
                                            onClick = { onSortChange(sortOrder) },
                                            label = { Text(sortOrder.label) },
                                        )
                                    }
                                }
                                if (visible.isNotEmpty()) {
                                    TextButton(onClick = onSelectVisible) {
                                        Text("Select all")
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MetricChip(text = "${visible.size} shown")
                                MetricChip(text = ByteFormatter.formatDecimal(visible.sumOf { it.sizeBytes }))
                                if (state.result.skippedSymlinks > 0) {
                                    MetricChip(text = "${state.result.skippedSymlinks} symlinks skipped")
                                }
                            }
                        }

                        if (visible.isEmpty()) {
                            item {
                                KerfEmptyState(
                                    title = "No matching stale files",
                                    description = "Try lowering the size or age threshold, or switch category filter.",
                                    iconRes = R.drawable.ic_age_radar,
                                    actionLabel = "Rescan",
                                    onAction = onRescan,
                                )
                            }
                        } else {
                            items(visible, key = { it.path }) { item ->
                                val selected = item.path in state.selectedPaths
                                OutlinedCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onToggleSelection(item.path) },
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.outlinedCardColors(
                                        containerColor = if (selected) {
                                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                    ),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = selected,
                                            onCheckedChange = { onToggleSelection(item.path) },
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = item.parentDisplay,
                                                style = LocalKerfTypography.current.monoPath,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                MetricChip(text = ByteFormatter.formatDecimal(item.sizeBytes))
                                                MetricChip(
                                                    text = "${item.ageDays}d old",
                                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                                )
                                                MetricChip(text = item.category.label)
                                            }
                                        }
                                        IconButton(onClick = { inspectedItem = item }) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_info),
                                                contentDescription = "Inspect ${item.name}",
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    inspectedItem?.let { item ->
                        ModalBottomSheet(onDismissRequest = { inspectedItem = null }) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp)
                                    .padding(bottom = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.path,
                                    style = LocalKerfTypography.current.monoPath,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MetricChip(text = ByteFormatter.formatDecimal(item.sizeBytes))
                                    MetricChip(text = "${item.ageDays}d untouched")
                                    MetricChip(text = item.category.label)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                if (item.category == AgeRadarCategory.VIDEO ||
                                    item.category == AgeRadarCategory.IMAGES ||
                                    item.category == AgeRadarCategory.AUDIO
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            inspectedItem = null
                                            onHandoff(ToolHandoff.OpenMediaConvert(listOf(item.path)))
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Compress / Scrub")
                                    }
                                }
                                if (FileShareHelper.isImageFileName(item.name)) {
                                    OutlinedButton(
                                        onClick = {
                                            inspectedItem = null
                                            onHandoff(ToolHandoff.OpenExifEdit(listOf(item.path)))
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Edit EXIF")
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        inspectedItem = null
                                        onHandoff(ToolHandoff.OpenChecksumInspector(item.path))
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Verify checksum")
                                }
                                Button(
                                    onClick = {
                                        inspectedItem = null
                                        onHandoff(ToolHandoff.OpenStorageTreemap(item.path.substringBeforeLast('/', "/")))
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("Inspect folder in Treemap")
                                }
                            }
                        }
                    }

                    if (state.showConfirmDialog) {
                        AlertDialog(
                            onDismissRequest = onDismissConfirm,
                            title = { Text("Move files to Trash?") },
                            text = {
                                Text(
                                    "${state.selectedPaths.size} selected file(s) totaling ${ByteFormatter.formatDecimal(state.selectedBytes)} will move to .KerfTrash and stay restorable for 30 days.",
                                )
                            },
                            confirmButton = {
                                Button(
                                    onClick = onConfirmMoveToTrash,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError,
                                    ),
                                ) {
                                    Text("Move to Trash")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = onDismissConfirm) {
                                    Text("Cancel")
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
