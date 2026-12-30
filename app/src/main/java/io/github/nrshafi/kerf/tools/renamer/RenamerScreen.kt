package io.github.nrshafi.kerf.tools.renamer

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.designsystem.PermissionBannerCard
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RenamerScreen(
    state: RenamerUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onSelectPreset: (String) -> Unit,
    onSelectFolderUri: (String) -> Unit,
    onUpdateConfig: ((RenameConfig) -> RenameConfig) -> Unit,
    onApplyRenames: () -> Unit,
    onOpenUndoSheet: () -> Unit,
    onDismissUndoSheet: () -> Unit,
    onUndoBatch: (RenameBatchRecord) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val semantic = LocalKerfColors.current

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

    val treeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onSelectFolderUri(uri.toString())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_renamer_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenUndoSheet) {
                        Icon(painter = painterResource(R.drawable.ic_undo), contentDescription = "Undo history")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (state.hasAllFilesAccess && state.selectedFolderPath.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${state.plan.activeRenames.size} to rename",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = if (state.plan.conflictCount > 0) {
                                    "${state.plan.conflictCount} conflict(s) must be resolved"
                                } else {
                                    "Saved to Undo journal automatically"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.plan.conflictCount > 0) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Button(
                            onClick = onApplyRenames,
                            enabled = state.plan.canApply && !state.isApplying,
                        ) {
                            Text(text = if (state.isApplying) "Renaming..." else "Apply")
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        if (!state.hasAllFilesAccess) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
                    .padding(16.dp),
            ) {
                PermissionBannerCard(
                    title = "All files access needed",
                    description = "Batch renamer previews and renames files in place with cycle-safe swaps and full Undo history.",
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
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Folder",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    "Download" to "Download",
                                    "Screenshots" to "Pictures/Screenshots",
                                    "Camera" to "DCIM/Camera",
                                ).forEach { (label, rel) ->
                                    FilterChip(
                                        selected = state.selectedFolderPath.endsWith("/$rel"),
                                        onClick = { onSelectPreset(rel) },
                                        label = { Text(text = label) },
                                    )
                                }
                                OutlinedButton(onClick = { treeLauncher.launch(null) }) {
                                    Text(text = "Pick folder")
                                }
                            }
                            if (state.selectedFolderPath.isNotBlank()) {
                                Text(
                                    text = "${state.selectedFolderPath} (${state.sourceFiles.size} files)",
                                    style = LocalKerfTypography.current.monoPath,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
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
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Rename rules",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = state.config.prefix,
                                    onValueChange = { v -> onUpdateConfig { it.copy(prefix = v) } },
                                    label = { Text(text = "Prefix") },
                                    placeholder = { Text(text = "{date}_") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = state.config.suffix,
                                    onValueChange = { v -> onUpdateConfig { it.copy(suffix = v) } },
                                    label = { Text(text = "Suffix") },
                                    placeholder = { Text(text = "_{00n}") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = state.config.findText,
                                    onValueChange = { v -> onUpdateConfig { it.copy(findText = v) } },
                                    label = { Text(text = "Find") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = state.config.replaceText,
                                    onValueChange = { v -> onUpdateConfig { it.copy(replaceText = v) } },
                                    label = { Text(text = "Replace") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (state.plan.regexError != null) {
                                Text(
                                    text = "Regex error: ${state.plan.regexError}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            OutlinedTextField(
                                value = state.config.extensionFilter,
                                onValueChange = { v -> onUpdateConfig { it.copy(extensionFilter = v) } },
                                label = { Text(text = "Filter extensions (optional)") },
                                placeholder = { Text(text = "jpg, png, pdf") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RenameCaseMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = state.config.caseMode == mode,
                                        onClick = { onUpdateConfig { it.copy(caseMode = mode) } },
                                        label = { Text(text = mode.label) },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text = "Use regex in Find", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = state.config.useRegex,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(useRegex = v) } },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text = "Prefix modified date (YYYY-MM-DD)", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = state.config.datePrefixEnabled,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(datePrefixEnabled = v) } },
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text = "Append sequence counter", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = state.config.numberingEnabled,
                                    onCheckedChange = { v -> onUpdateConfig { it.copy(numberingEnabled = v) } },
                                )
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Live preview (${state.plan.items.size} items)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (state.selectedFolderPath.isBlank()) {
                    item {
                        KerfEmptyState(
                            title = "Select a folder to begin",
                            description = "Pick Download, Screenshots, Camera, or any folder to preview batch renames.",
                            iconRes = R.drawable.ic_rename,
                        )
                    }
                } else if (state.plan.items.isEmpty()) {
                    item {
                        KerfEmptyState(
                            title = "No matching files",
                            description = "Try clearing the extension filter or choosing another folder.",
                            iconRes = R.drawable.ic_folder,
                        )
                    }
                } else {
                    items(state.plan.items, key = { it.originalPath }) { item ->
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (item.conflictError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
                            ),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = item.originalName,
                                        style = LocalKerfTypography.current.monoPath,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (item.conflictError != null) {
                                        MetricChip(
                                            text = "Conflict",
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.error,
                                        )
                                    } else if (item.unchanged) {
                                        MetricChip(text = "Same")
                                    } else {
                                        MetricChip(
                                            text = "Rename",
                                            containerColor = semantic.savingsContainer,
                                            contentColor = semantic.savings,
                                        )
                                    }
                                }
                                if (!item.unchanged) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "→ ${item.targetName}",
                                        style = LocalKerfTypography.current.monoPath,
                                        color = if (item.conflictError != null) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (item.conflictError != null) {
                                    Text(
                                        text = item.conflictError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.showUndoSheet) {
            ModalBottomSheet(onDismissRequest = onDismissUndoSheet) {
                val formatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(text = "Rename Undo history", style = MaterialTheme.typography.titleMedium)
                    if (state.undoBatches.isEmpty()) {
                        Text(
                            text = "No rename batches recorded yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        state.undoBatches.forEach { batch ->
                            OutlinedCard(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${batch.renames.size} file(s) · ${formatter.format(Date(batch.timestampMillis))}",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = batch.folderPath,
                                            style = LocalKerfTypography.current.monoPath,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    if (batch.reverted) {
                                        MetricChip(text = "Undone")
                                    } else {
                                        TextButton(onClick = { onUndoBatch(batch) }) {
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
}
