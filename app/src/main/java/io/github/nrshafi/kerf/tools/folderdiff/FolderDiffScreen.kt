package io.github.nrshafi.kerf.tools.folderdiff

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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

private val FOLDER_PRESETS = listOf("Download", "Documents", "Pictures", "DCIM")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderDiffScreen(
    state: FolderDiffUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onLeftPreset: (String) -> Unit,
    onRightPreset: (String) -> Unit,
    onLeftTreeUri: (String) -> Unit,
    onRightTreeUri: (String) -> Unit,
    onSwapFolders: () -> Unit,
    onModeChange: (FolderDiffMode) -> Unit,
    onCompare: () -> Unit,
    onTabChange: (FolderDiffFilterTab) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val leftPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onLeftTreeUri(uri.toString())
    }
    val rightPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onRightTreeUri(uri.toString())
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.statusMessage) {
        if (!state.statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(state.statusMessage)
            onStatusMessageShown()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_folder_diff_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onSwapFolders) {
                        Text("Swap")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        if (!state.hasAllFilesAccess) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
            ) {
                PermissionBannerCard(
                    title = "All files access needed",
                    description = "Grant All files access so Kerf can recursively compare two local folders offline.",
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
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                FolderPickerCard(
                    label = "Left (base) folder",
                    path = state.leftPath,
                    onPickClick = { leftPicker.launch(null) },
                    onPresetClick = onLeftPreset,
                )
            }
            item {
                FolderPickerCard(
                    label = "Right (target) folder",
                    path = state.rightPath,
                    onPickClick = { rightPicker.launch(null) },
                    onPresetClick = onRightPreset,
                )
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FolderDiffMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.mode == mode,
                            onClick = { onModeChange(mode) },
                            label = { Text(mode.label) },
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Button(onClick = onCompare, enabled = !state.isComparing) {
                        Text("Compare")
                    }
                }
            }

            if (state.isComparing) {
                item {
                    KerfLoadingState(label = "Comparing folders")
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                item {
                    KerfErrorCard(
                        title = "Comparison failed",
                        message = state.errorMessage,
                    )
                }
            }

            val summary = state.summary
            if (summary != null && !state.isComparing) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MetricChip(
                            text = "+${summary.addedCount} added",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        MetricChip(
                            text = "-${summary.removedCount} removed",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        MetricChip(
                            text = "~${summary.modifiedCount} modified",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        MetricChip(text = "=${summary.identicalCount} same")
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val report = FolderDiffEngine.formatReport(state.leftPath, state.rightPath, summary)
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Kerf folder diff", report))
                                onShowMessage("Diff report copied")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Copy report")
                        }
                        OutlinedButton(
                            onClick = {
                                val report = FolderDiffEngine.formatReport(state.leftPath, state.rightPath, summary)
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, report)
                                }
                                context.startActivity(Intent.createChooser(send, "Share diff report"))
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Share report")
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Filter relative path") },
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FolderDiffFilterTab.entries.forEach { tab ->
                            FilterChip(
                                selected = state.activeTab == tab,
                                onClick = { onTabChange(tab) },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                }

                val visible = state.visibleEntries
                if (visible.isEmpty()) {
                    item {
                        KerfEmptyState(
                            title = "No entries in this view",
                            description = if (state.activeTab == FolderDiffFilterTab.CHANGES) {
                                "Both folders appear identical under the selected comparison mode."
                            } else {
                                "Try switching filter tabs or clearing your search query."
                            },
                            iconRes = R.drawable.ic_folder_diff,
                        )
                    }
                } else {
                    items(visible, key = { "${it.status.name}:${it.relativePath}" }) { entry ->
                        val badgeColors = when (entry.status) {
                            DiffEntryStatus.ADDED -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
                            DiffEntryStatus.REMOVED -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
                            DiffEntryStatus.MODIFIED -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                            DiffEntryStatus.IDENTICAL -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = entry.relativePath,
                                        style = LocalKerfTypography.current.monoPath,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    MetricChip(
                                        text = entry.status.label,
                                        containerColor = badgeColors.first,
                                        contentColor = badgeColors.second,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                val sizeInfo = buildString {
                                    if (entry.leftSizeBytes != null) {
                                        append("L: ")
                                        append(ByteFormatter.formatDecimal(entry.leftSizeBytes))
                                    }
                                    if (entry.leftSizeBytes != null && entry.rightSizeBytes != null) {
                                        append("  ·  ")
                                    }
                                    if (entry.rightSizeBytes != null) {
                                        append("R: ")
                                        append(ByteFormatter.formatDecimal(entry.rightSizeBytes))
                                    }
                                }
                                Text(
                                    text = "${entry.detail}  ·  $sizeInfo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderPickerCard(
    label: String,
    path: String,
    onPickClick: () -> Unit,
    onPresetClick: (String) -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(onClick = onPickClick) {
                    Text("Browse")
                }
            }
            Text(
                text = path,
                style = LocalKerfTypography.current.monoPath,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FOLDER_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = path.endsWith("/$preset"),
                        onClick = { onPresetClick(preset) },
                        label = { Text(preset) },
                    )
                }
            }
        }
    }
}
