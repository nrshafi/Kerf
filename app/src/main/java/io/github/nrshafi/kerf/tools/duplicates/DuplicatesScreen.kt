package io.github.nrshafi.kerf.tools.duplicates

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
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.designsystem.PermissionBannerCard
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesScreen(
    state: DuplicatesUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onRescan: () -> Unit,
    onCancelScan: () -> Unit,
    onToggleFile: (String, String) -> Unit,
    onSelectKeepOldest: () -> Unit,
    onSelectKeepNewest: () -> Unit,
    onClearSelection: () -> Unit,
    onRequestMoveToTrash: () -> Unit,
    onDismissConfirmTrash: () -> Unit,
    onConfirmMoveToTrash: () -> Unit,
    onOpenTrash: () -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val statusMessage = (state as? DuplicatesUiState.Loaded)?.statusMessage
    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            onStatusMessageShown()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_duplicates_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenTrash) {
                        Icon(
                            painter = painterResource(R.drawable.ic_restore),
                            contentDescription = "Open Trash",
                        )
                    }
                    if (state !is DuplicatesUiState.Scanning) {
                        IconButton(onClick = onRescan) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = "Rescan duplicates",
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
            if (state is DuplicatesUiState.Loaded && state.selectedPaths.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${state.selectedPaths.size} duplicate(s) selected",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${ByteFormatter.formatDecimal(state.selectedBytes)} will move to Trash",
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = onRequestMoveToTrash,
                            enabled = !state.isMovingToTrash,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Move to Trash")
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        when (state) {
            DuplicatesUiState.NeedsPermission -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(16.dp),
                ) {
                    PermissionBannerCard(
                        title = "All files access needed",
                        description = "Exact duplicate finder scans internal storage locally using size, partial hash, and full SHA-256 verification.",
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
            DuplicatesUiState.Idle -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    KerfEmptyState(
                        title = "Ready to scan",
                        description = "Find byte-for-byte duplicate files using exact size, partial hash, and full SHA-256.",
                        iconRes = R.drawable.ic_duplicates,
                        actionLabel = "Start scan",
                        onAction = onRescan,
                    )
                }
            }
            is DuplicatesUiState.Scanning -> {
                val p = state.progress
                val detail = when (p.stage) {
                    DuplicateScanStage.WALKING_SIZES -> "${p.scannedFiles} files checked · ${p.skippedCount} skipped"
                    DuplicateScanStage.PARTIAL_HASHING -> "Hashed ${p.hashedFiles}/${p.candidateFiles} size candidates"
                    DuplicateScanStage.FULL_HASHING -> "Verified ${p.hashedFiles}/${p.candidateFiles} · ${p.groupsFound} group(s)"
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    KerfLoadingState(
                        label = p.stage.label,
                        detail = detail,
                        onCancel = onCancelScan,
                    )
                }
            }
            is DuplicatesUiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(16.dp),
                ) {
                    KerfErrorCard(
                        title = "Scan error",
                        message = state.message,
                        onRetry = onRescan,
                    )
                }
            }
            is DuplicatesUiState.Loaded -> {
                if (state.groups.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        KerfEmptyState(
                            title = "No exact duplicates found",
                            description = "Scanned ${state.scannedFiles} files (skipped ${state.skippedCount} symlinks, Trash, or restricted entries).",
                            iconRes = R.drawable.ic_check,
                            actionLabel = "Scan again",
                            onAction = onRescan,
                        )
                    }
                } else {
                    val dateFormatter = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            DuplicateSummaryCard(
                                groupCount = state.groups.size,
                                reclaimableBytes = state.totalReclaimableBytes,
                                scannedFiles = state.scannedFiles,
                                skippedCount = state.skippedCount,
                                hasSelection = state.selectedPaths.isNotEmpty(),
                                onSelectKeepOldest = onSelectKeepOldest,
                                onSelectKeepNewest = onSelectKeepNewest,
                                onClearSelection = onClearSelection,
                            )
                        }
                        if (state.isMovingToTrash) {
                            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                        }
                        items(items = state.groups, key = { it.sha256 }) { group ->
                            DuplicateGroupCard(
                                group = group,
                                selectedPaths = state.selectedPaths,
                                dateFormatter = dateFormatter,
                                enabled = !state.isMovingToTrash,
                                onToggleFile = { path -> onToggleFile(group.sha256, path) },
                            )
                        }
                        item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }

                if (state.showConfirmTrashDialog) {
                    AlertDialog(
                        onDismissRequest = onDismissConfirmTrash,
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        },
                        title = { Text(text = "Move duplicates to Trash?") },
                        text = {
                            Text(
                                text = "Moves ${state.selectedPaths.size} duplicate file(s) totaling ${ByteFormatter.formatDecimal(state.selectedBytes)} to Kerf Trash. At least one copy in every group stays untouched.",
                                style = MaterialTheme.typography.bodyMedium,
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
                                Text(text = "Move to Trash")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = onDismissConfirmTrash) {
                                Text(text = "Cancel")
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DuplicateSummaryCard(
    groupCount: Int,
    reclaimableBytes: Long,
    scannedFiles: Int,
    skippedCount: Int,
    hasSelection: Boolean,
    onSelectKeepOldest: () -> Unit,
    onSelectKeepNewest: () -> Unit,
    onClearSelection: () -> Unit,
) {
    val semantic = LocalKerfColors.current
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "$groupCount duplicate group(s)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Scanned $scannedFiles files · $skippedCount skipped",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MetricChip(
                    text = "${ByteFormatter.formatDecimal(reclaimableBytes)} reclaimable",
                    containerColor = semantic.savingsContainer,
                    contentColor = semantic.savings,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = false,
                    onClick = onSelectKeepOldest,
                    label = { Text(text = "Keep oldest") },
                )
                FilterChip(
                    selected = false,
                    onClick = onSelectKeepNewest,
                    label = { Text(text = "Keep newest") },
                )
                if (hasSelection) {
                    FilterChip(
                        selected = false,
                        onClick = onClearSelection,
                        label = { Text(text = "Clear") },
                    )
                }
            }
        }
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateGroup,
    selectedPaths: Set<String>,
    dateFormatter: SimpleDateFormat,
    enabled: Boolean,
    onToggleFile: (String) -> Unit,
) {
    val semantic = LocalKerfColors.current
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "${group.files.size} copies · ${ByteFormatter.formatDecimal(group.sizeBytes)} each",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "SHA-256 ${group.sha256.take(12)}…",
                        style = LocalKerfTypography.current.monoPath,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MetricChip(text = "${ByteFormatter.formatDecimal(group.reclaimableBytes)} extra")
            }
            Spacer(modifier = Modifier.height(8.dp))
            group.files.forEachIndexed { index, file ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                val isSelected = file.path in selectedPaths
                val isProtected = DuplicateSelectionGuard.isLastProtectedCopy(group, file.path, selectedPaths)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled && !isProtected) { onToggleFile(file.path) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleFile(file.path) },
                        enabled = enabled && !isProtected,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${file.parentPath} · ${dateFormatter.format(Date(file.lastModifiedMillis))}",
                            style = LocalKerfTypography.current.monoPath,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isProtected) {
                        Spacer(modifier = Modifier.width(6.dp))
                        MetricChip(
                            text = "Kept",
                            containerColor = semantic.savingsContainer,
                            contentColor = semantic.savings,
                        )
                    }
                }
            }
        }
    }
}
