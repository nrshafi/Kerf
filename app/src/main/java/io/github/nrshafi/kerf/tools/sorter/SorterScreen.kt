package io.github.nrshafi.kerf.tools.sorter

import android.widget.Toast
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.KerfLoadingState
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
fun SorterScreen(
    state: SorterUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onToggleDownloads: (Boolean) -> Unit,
    onToggleScreenshots: (Boolean) -> Unit,
    onOpenAddSource: () -> Unit,
    onDismissAddSource: () -> Unit,
    onAddCustomSource: (String) -> Unit,
    onToggleCustomSource: (String, Boolean) -> Unit,
    onRemoveCustomSource: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onToggleRuleEnabled: (String) -> Unit,
    onToggleRuleYearMonth: (String) -> Unit,
    onOpenAddRule: () -> Unit,
    onDismissAddRule: () -> Unit,
    onAddCustomRule: (String, SortSourceId, String, String, String, Boolean) -> Unit,
    onDeleteCustomRule: (String) -> Unit,
    onEditRule: (SortRule) -> Unit,
    onDismissRuleEditor: () -> Unit,
    onSaveEditedRule: (String, String, String, String) -> Unit,
    onResetRules: () -> Unit,
    onPreviewSort: () -> Unit,
    onDismissDryRun: () -> Unit,
    onTogglePlannedItem: (String) -> Unit,
    onSelectAllPlanned: (Boolean) -> Unit,
    onApplySort: () -> Unit,
    onOpenUndoSheet: () -> Unit,
    onDismissUndoSheet: () -> Unit,
    onUndoBatch: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
    onHandoff: (io.github.nrshafi.kerf.core.plugin.ToolHandoff) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val treePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            onAddCustomSource(treeUri.toString())
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onStatusMessageShown()
    }

    val activeUndoCount = state.undoBatches.count { !it.reverted }
    val anySourceEnabled = state.config.downloadsEnabled ||
        state.config.screenshotsEnabled ||
        state.config.customSources.any { it.enabled }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = "Auto-sorter") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenUndoSheet) {
                        Icon(
                            painter = painterResource(R.drawable.ic_undo),
                            contentDescription = "Undo history ($activeUndoCount)",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (state.hasAllFilesAccess) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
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
                        TextButton(onClick = onOpenUndoSheet) {
                            Text(text = "Undo ($activeUndoCount)")
                        }
                        Button(
                            onClick = onPreviewSort,
                            enabled = !state.isWorking && anySourceEnabled,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "Preview sort")
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        if (state.isWorking) {
            KerfLoadingState(
                label = "Preparing file moves...",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!state.hasAllFilesAccess) {
                    item {
                        PermissionBannerCard(
                            title = "All files access needed",
                            description = "Auto-sorter organizes top-level files in Download, Pictures/Screenshots, and your custom folders with a mandatory dry-run preview and Undo journal.",
                            actionLabel = "Grant access",
                            onAction = {
                                try {
                                    context.startActivity(StoragePermissionHelper.buildAllFilesAccessIntent(context))
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Unable to open system storage settings", Toast.LENGTH_SHORT).show()
                                }
                            },
                        )
                    }
                }

                item {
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
                                Text(
                                    text = "Watched folders",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                TextButton(onClick = onOpenAddSource) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_add),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(text = "Add folder")
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            SourceToggleRow(
                                title = "Downloads",
                                path = "/storage/emulated/0/Download",
                                checked = state.config.downloadsEnabled,
                                onCheckedChange = onToggleDownloads,
                                onInspectFolder = {
                                    onHandoff(io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenStorageTreemap("/storage/emulated/0/Download"))
                                },
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            SourceToggleRow(
                                title = "Screenshots",
                                path = "/storage/emulated/0/Pictures/Screenshots",
                                checked = state.config.screenshotsEnabled,
                                onCheckedChange = onToggleScreenshots,
                                onInspectFolder = {
                                    onHandoff(io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenStorageTreemap("/storage/emulated/0/Pictures/Screenshots"))
                                },
                            )
                            for (custom in state.config.customSources) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 8.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = custom.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = custom.path,
                                            style = LocalKerfTypography.current.monoPath,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            onHandoff(io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenStorageTreemap(custom.path))
                                        },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_treemap),
                                            contentDescription = "Inspect ${custom.label} in Treemap",
                                        )
                                    }
                                    IconButton(onClick = { onRemoveCustomSource(custom.id) }) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_close),
                                            contentDescription = "Remove ${custom.label}",
                                        )
                                    }
                                    Switch(
                                        checked = custom.enabled,
                                        onCheckedChange = { onToggleCustomSource(custom.id, it) },
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Excluded folders (${state.excludedFolders.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Never sorted or deleted by any Kerf tool.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = onOpenSettings) {
                                Text(text = "Manage")
                            }
                        }
                    }
                }

                if (state.showAddSourceDialog) {
                    item {
                        AddSourceFolderDialog(
                            onDismiss = onDismissAddSource,
                            onPickTree = {
                                onDismissAddSource()
                                treePickerLauncher.launch(null)
                            },
                            onAddPath = onAddCustomSource,
                        )
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Sorting rules",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onOpenAddRule) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_add),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(text = "Add rule")
                            }
                            TextButton(onClick = onResetRules) {
                                Text(text = "Reset")
                            }
                        }
                    }
                }

                items(items = state.config.rules, key = { it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        onToggleEnabled = { onToggleRuleEnabled(rule.id) },
                        onToggleYearMonth = { onToggleRuleYearMonth(rule.id) },
                        onEdit = { onEditRule(rule) },
                        onDelete = if (rule.id.startsWith("custom_")) {
                            { onDeleteCustomRule(rule.id) }
                        } else {
                            null
                        },
                    )
                }

                item {
                    Text(
                        text = "Pattern rules (with filename keywords) match before generic extension-only rules. Always skips hidden dotfiles, partial downloads (.crdownload, .part, .download, .tmp), subfolders, and symbolic links.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
        }
    }

    if (state.showDryRunSheet && state.activePlan != null) {
        DryRunPreviewSheet(
            plan = state.activePlan,
            onDismiss = onDismissDryRun,
            onToggleItem = onTogglePlannedItem,
            onSelectAll = onSelectAllPlanned,
            onApply = onApplySort,
        )
    }

    if (state.showUndoSheet) {
        UndoHistorySheet(
            batches = state.undoBatches,
            onDismiss = onDismissUndoSheet,
            onUndoBatch = onUndoBatch,
        )
    }

    if (state.showAddRuleDialog) {
        AddRuleDialog(
            onDismiss = onDismissAddRule,
            onCreate = onAddCustomRule,
        )
    }

    state.editingRule?.let { rule ->
        EditRuleDialog(
            rule = rule,
            onDismiss = onDismissRuleEditor,
            onSave = { exts, pattern, subfolder -> onSaveEditedRule(rule.id, exts, pattern, subfolder) },
        )
    }
}

@Composable
private fun SourceToggleRow(
    title: String,
    path: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onInspectFolder: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = path,
                style = LocalKerfTypography.current.monoPath,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onInspectFolder) {
            Icon(
                painter = painterResource(R.drawable.ic_treemap),
                contentDescription = "Inspect $title in Treemap",
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun RuleCard(
    rule: SortRule,
    onToggleEnabled: () -> Unit,
    onToggleYearMonth: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = rule.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val destLabel = buildString {
                        append(if (rule.source == SortSourceId.DOWNLOADS) "Download/" else "Screenshots/")
                        if (rule.destinationSubfolder.isNotBlank()) append("${rule.destinationSubfolder}/")
                        if (rule.groupByYearMonth) append("YYYY-MM/")
                    }
                    Text(
                        text = destLabel,
                        style = LocalKerfTypography.current.monoPath,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = "Delete ${rule.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        painter = painterResource(R.drawable.ic_tune),
                        contentDescription = "Edit ${rule.name}",
                    )
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = { onToggleEnabled() },
                )
            }
            if (rule.nameContains.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                MetricChip(text = "contains: \"${rule.nameContains}\"")
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = rule.extensions.ifEmpty { listOf("any extension") }.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                FilterChip(
                    selected = rule.groupByYearMonth,
                    onClick = onToggleYearMonth,
                    label = { Text(text = "YYYY-MM") },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DryRunPreviewSheet(
    plan: SortPlan,
    onDismiss: () -> Unit,
    onToggleItem: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onApply: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Dry-run preview",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            if (plan.items.isEmpty()) {
                KerfEmptyState(
                    title = "Nothing to organize",
                    description = "No matching top-level files were found. (${plan.skippedCount} items skipped safely.)",
                    iconRes = R.drawable.ic_check,
                )
            } else {
                Text(
                    text = "${plan.selectedItems.size} of ${plan.items.size} selected · ${ByteFormatter.formatDecimal(plan.totalSelectedBytes)} · ${plan.skippedCount} skipped",
                    style = LocalKerfTypography.current.monoMetric,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    plan.groupedCounts.entries.forEach { (bucket, count) ->
                        MetricChip(text = "${bucket.substringAfterLast('/')}: $count")
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { onSelectAll(true) }, label = { Text(text = "Select all") })
                    AssistChip(onClick = { onSelectAll(false) }, label = { Text(text = "Clear") })
                }
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp),
                ) {
                    items(items = plan.items, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleItem(item.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = item.included,
                                onCheckedChange = { onToggleItem(item.id) },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "-> ${item.destinationBucket}/${item.destinationPath.substringAfterLast('/')}",
                                    style = LocalKerfTypography.current.monoPath,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = ByteFormatter.formatDecimal(item.sizeBytes),
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onApply,
                    enabled = plan.selectedItems.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Apply sort (${plan.selectedItems.size} files)")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UndoHistorySheet(
    batches: List<SortBatchRecord>,
    onDismiss: () -> Unit,
    onUndoBatch: (String) -> Unit,
) {
    val formatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Undo history",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (batches.isEmpty()) {
                KerfEmptyState(
                    title = "No sort batches yet",
                    description = "Applied Auto-Sorter runs are saved here (last 25 batches) so you can restore files anytime.",
                    iconRes = R.drawable.ic_undo,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items = batches, key = { it.batchId }) { batch ->
                        OutlinedCard(
                            shape = MaterialTheme.shapes.small,
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = formatter.format(Date(batch.timestampMillis)),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${batch.moves.size} files · ${ByteFormatter.formatDecimal(batch.totalBytes)}",
                                        style = LocalKerfTypography.current.monoPath,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (batch.reverted) {
                                    MetricChip(text = "Reverted")
                                } else {
                                    TextButton(onClick = { onUndoBatch(batch.batchId) }) {
                                        Text(text = "Undo")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddRuleDialog(
    onDismiss: () -> Unit,
    onCreate: (String, SortSourceId, String, String, String, Boolean) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var source by remember { mutableStateOf(SortSourceId.DOWNLOADS) }
    var extensionsText by remember { mutableStateOf("") }
    var patternText by remember { mutableStateOf("") }
    var subfolderText by remember { mutableStateOf("") }
    var groupByYearMonth by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Add custom rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(text = "Rule name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = source == SortSourceId.DOWNLOADS,
                        onClick = { source = SortSourceId.DOWNLOADS },
                        label = { Text(text = "Downloads") },
                    )
                    FilterChip(
                        selected = source == SortSourceId.SCREENSHOTS,
                        onClick = { source = SortSourceId.SCREENSHOTS },
                        label = { Text(text = "Screenshots") },
                    )
                }
                OutlinedTextField(
                    value = patternText,
                    onValueChange = { patternText = it },
                    label = { Text(text = "Filename contains (optional)") },
                    placeholder = { Text(text = "e.g. invoice, receipt") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = extensionsText,
                    onValueChange = { extensionsText = it },
                    label = { Text(text = "Extensions (optional, comma-separated)") },
                    placeholder = { Text(text = "e.g. pdf, csv") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = subfolderText,
                    onValueChange = { subfolderText = it },
                    label = { Text(text = "Destination subfolder") },
                    placeholder = { Text(text = "e.g. Finance") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FilterChip(
                    selected = groupByYearMonth,
                    onClick = { groupByYearMonth = !groupByYearMonth },
                    label = { Text(text = "Group into YYYY-MM") },
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, source, extensionsText, patternText, subfolderText, groupByYearMonth) },
            ) {
                Text(text = "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}

@Composable
private fun EditRuleDialog(
    rule: SortRule,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
) {
    var extensionsText by remember(rule.id) { mutableStateOf(rule.extensions.joinToString(", ")) }
    var patternText by remember(rule.id) { mutableStateOf(rule.nameContains) }
    var subfolderText by remember(rule.id) { mutableStateOf(rule.destinationSubfolder) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Edit ${rule.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = patternText,
                    onValueChange = { patternText = it },
                    label = { Text(text = "Filename contains (optional)") },
                    placeholder = { Text(text = "e.g. invoice") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = extensionsText,
                    onValueChange = { extensionsText = it },
                    label = { Text(text = "Extensions (comma-separated)") },
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = subfolderText,
                    onValueChange = { subfolderText = it },
                    label = { Text(text = "Destination subfolder") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(extensionsText, patternText, subfolderText) }) {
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

@Composable
private fun AddSourceFolderDialog(
    onDismiss: () -> Unit,
    onPickTree: () -> Unit,
    onAddPath: (String) -> Unit,
) {
    var rawPath by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Add watched folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Pick a folder inside internal storage or enter a relative path (uses Download sorting rules inside that folder).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onPickTree,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Pick folder")
                }
                OutlinedTextField(
                    value = rawPath,
                    onValueChange = { rawPath = it },
                    label = { Text(text = "Relative path") },
                    placeholder = { Text(text = "e.g. Documents/Inbox") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAddPath(rawPath) },
                enabled = rawPath.isNotBlank(),
            ) {
                Text(text = "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}
