package io.github.nrshafi.kerf.tools.trash

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.designsystem.PermissionBannerCard
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import io.github.nrshafi.kerf.core.storage.TrashEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
    state: TrashUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onRefresh: () -> Unit,
    onToggleSelection: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onRestoreOne: (String) -> Unit,
    onRestoreSelected: () -> Unit,
    onRequestDeleteSelected: () -> Unit,
    onDismissDeleteDialog: () -> Unit,
    onConfirmPermanentDelete: () -> Unit,
    onRequestEmptyTrash: () -> Unit,
    onDismissEmptyTrashDialog: () -> Unit,
    onConfirmEmptyTrash: () -> Unit,
    onStatusMessageShown: () -> Unit,
    onHandoff: (io.github.nrshafi.kerf.core.plugin.ToolHandoff) -> Unit = {},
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

    val statusMessage = (state as? TrashUiState.Loaded)?.statusMessage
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
                title = { Text(text = stringResource(R.string.tool_trash_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    if (state is TrashUiState.Loaded && state.entries.isNotEmpty()) {
                        TextButton(
                            onClick = onRequestEmptyTrash,
                            enabled = !state.isBusy,
                        ) {
                            Text(text = "Empty", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "Refresh Trash",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (state is TrashUiState.Loaded && state.selectedIds.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onRestoreSelected,
                            enabled = !state.isBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_restore),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Restore (${state.selectedIds.size})")
                        }
                        Button(
                            onClick = onRequestDeleteSelected,
                            enabled = !state.isBusy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Delete (${ByteFormatter.formatDecimal(state.selectedSizeBytes)})")
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        when (state) {
            TrashUiState.NeedsPermission -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(16.dp),
                ) {
                    PermissionBannerCard(
                        title = "All files access needed",
                        description = "Trash needs All files access to restore files to their original folders and purge expired items on internal storage.",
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
            TrashUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    KerfLoadingState(label = "Loading Trash")
                }
            }
            is TrashUiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(16.dp),
                ) {
                    KerfErrorCard(
                        title = "Unable to load Trash",
                        message = state.message,
                        onRetry = onRefresh,
                    )
                }
            }
            is TrashUiState.Loaded -> {
                if (state.entries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        KerfEmptyState(
                            title = "Trash is empty",
                            description = "Deleted files from Treemap, Duplicate finder, and WhatsApp cleanup land here hidden with .nomedia for 30 days.",
                            iconRes = R.drawable.ic_restore,
                        )
                    }
                } else {
                    val nowMillis = remember(state.entries) { System.currentTimeMillis() }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            TrashSummaryCard(
                                itemCount = state.entries.size,
                                totalSizeBytes = state.totalSizeBytes,
                                selectedCount = state.selectedIds.size,
                                isBusy = state.isBusy,
                                onSelectAll = onSelectAll,
                                onClearSelection = onClearSelection,
                            )
                        }
                        if (state.isBusy) {
                            item {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                        items(items = state.entries, key = { it.id }) { entry ->
                            val parentPath = entry.originalPath.substringBeforeLast('/', "/")
                            TrashEntryRow(
                                entry = entry,
                                selected = entry.id in state.selectedIds,
                                daysLeft = daysRemainingInTrash(entry.deletedAtMillis, nowMillis),
                                enabled = !state.isBusy,
                                onToggle = { onToggleSelection(entry.id) },
                                onRestore = { onRestoreOne(entry.id) },
                                onInspectFolder = {
                                    onHandoff(io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenStorageTreemap(parentPath))
                                },
                            )
                        }
                        item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }

                val pendingIds = state.pendingPermanentDeleteIds
                if (!pendingIds.isNullOrEmpty()) {
                    val bytes = state.entries.filter { it.id in pendingIds }.sumOf { it.sizeBytes.coerceAtLeast(0L) }
                    PermanentDeleteConfirmDialog(
                        title = "Delete ${pendingIds.size} item(s) permanently?",
                        description = "This permanently frees ${ByteFormatter.formatDecimal(bytes)} and cannot be undone.",
                        confirmLabel = "Delete permanently",
                        onDismiss = onDismissDeleteDialog,
                        onConfirm = onConfirmPermanentDelete,
                    )
                }

                if (state.showEmptyTrashDialog) {
                    PermanentDeleteConfirmDialog(
                        title = "Empty Trash?",
                        description = "This permanently deletes all ${state.entries.size} item(s) totaling ${ByteFormatter.formatDecimal(state.totalSizeBytes)}. This cannot be undone.",
                        confirmLabel = "Empty Trash",
                        onDismiss = onDismissEmptyTrashDialog,
                        onConfirm = onConfirmEmptyTrash,
                    )
                }
            }
        }
    }
}

@Composable
private fun TrashSummaryCard(
    itemCount: Int,
    totalSizeBytes: Long,
    selectedCount: Int,
    isBusy: Boolean,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
) {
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
                        text = ByteFormatter.formatDecimal(totalSizeBytes),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "$itemCount item(s) · hidden from gallery with .nomedia",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MetricChip(
                    text = "30d auto-purge",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Items older than 30 days are purged automatically when Kerf opens.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (selectedCount < itemCount) {
                    TextButton(onClick = onSelectAll, enabled = !isBusy) {
                        Text(text = "Select all")
                    }
                } else {
                    TextButton(onClick = onClearSelection, enabled = !isBusy) {
                        Text(text = "Clear")
                    }
                }
            }
        }
    }
}

@Composable
private fun TrashEntryRow(
    entry: TrashEntry,
    selected: Boolean,
    daysLeft: Int,
    enabled: Boolean,
    onToggle: () -> Unit,
    onRestore: () -> Unit,
    onInspectFolder: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onToggle),
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggle() },
                enabled = enabled,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val parentPath = entry.originalPath.substringBeforeLast('/', "/")
                Text(
                    text = parentPath,
                    style = LocalKerfTypography.current.monoPath,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (entry.isDirectory) {
                            "${ByteFormatter.formatDecimal(entry.sizeBytes)} · ${entry.fileCount} files"
                        } else {
                            ByteFormatter.formatDecimal(entry.sizeBytes)
                        },
                        style = LocalKerfTypography.current.monoMetric,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MetricChip(text = "${daysLeft}d left")
                }
            }
            IconButton(
                onClick = onInspectFolder,
                enabled = enabled,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_treemap),
                    contentDescription = "Inspect folder in Treemap",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onRestore,
                enabled = enabled,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_restore),
                    contentDescription = "Restore ${entry.displayName}",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun PermanentDeleteConfirmDialog(
    title: String,
    description: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                painter = painterResource(R.drawable.ic_warning),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = { Text(text = title) },
        text = { Text(text = description, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(text = confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}
