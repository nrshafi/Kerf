package io.github.nrshafi.kerf.tools.apks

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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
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
import io.github.nrshafi.kerf.core.storage.FileShareHelper
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkManagerScreen(
    state: ApkManagerUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onTabChange: (ApkManagerTab) -> Unit,
    onRescanLocal: () -> Unit,
    onLocalFilterChange: (ApkLocalFilter) -> Unit,
    onToggleLocalSelection: (String) -> Unit,
    onSelectStaleInstalled: () -> Unit,
    onClearLocalSelection: () -> Unit,
    onRequestTrashSelected: () -> Unit,
    onDismissTrashDialog: () -> Unit,
    onConfirmTrashSelected: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSystemApps: () -> Unit,
    onExportApp: (InstalledAppItem) -> Unit,
    onOpenTrash: () -> Unit,
    onStatusMessageShown: () -> Unit,
    onHandoff: (io.github.nrshafi.kerf.core.plugin.ToolHandoff) -> Unit = {},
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
        val actionLabel = if (msg.contains("Trash")) "Trash" else null
        val res = snackbarHostState.showSnackbar(message = msg, actionLabel = actionLabel)
        if (res == SnackbarResult.ActionPerformed) onOpenTrash()
        onStatusMessageShown()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_apk_manager_title)) },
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
                    if (state.activeTab == ApkManagerTab.LOCAL_APKS) {
                        IconButton(onClick = onRescanLocal) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = "Rescan APKs",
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
            if (state.activeTab == ApkManagerTab.LOCAL_APKS && state.selectedLocalPaths.isNotEmpty()) {
                val bytes = state.localApks
                    .filter { it.path in state.selectedLocalPaths }
                    .sumOf { it.sizeBytes }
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
                                text = "${state.selectedLocalPaths.size} APK(s) selected",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = ByteFormatter.formatDecimal(bytes),
                                style = LocalKerfTypography.current.monoMetric,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(
                            onClick = onRequestTrashSelected,
                            enabled = !state.isDeleting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Text(text = "Move to Trash")
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            PrimaryTabRow(
                selectedTabIndex = state.activeTab.ordinal,
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                ApkManagerTab.entries.forEach { tab ->
                    Tab(
                        selected = state.activeTab == tab,
                        onClick = { onTabChange(tab) },
                        text = { Text(text = tab.label) },
                    )
                }
            }

            when (state.activeTab) {
                ApkManagerTab.LOCAL_APKS -> {
                    if (!state.hasAllFilesAccess) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            PermissionBannerCard(
                                title = "All files access needed",
                                description = "Grant access to scan Download, Documents, and Android/media for stale or already-installed APK installers.",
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
                    } else if (state.isScanningLocal) {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            KerfLoadingState(label = "Scanning APK installers")
                        }
                    } else if (state.errorMessage != null) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            KerfErrorCard(
                                title = "Scan error",
                                message = state.errorMessage,
                                onRetry = onRescanLocal,
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ApkLocalFilter.entries.forEach { filter ->
                                FilterChip(
                                    selected = state.localFilter == filter,
                                    onClick = { onLocalFilterChange(filter) },
                                    label = { Text(text = filter.label) },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${state.filteredLocalApks.size} installer(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row {
                                TextButton(onClick = onSelectStaleInstalled) {
                                    Text(text = "Select stale")
                                }
                                if (state.selectedLocalPaths.isNotEmpty()) {
                                    TextButton(onClick = onClearLocalSelection) {
                                        Text(text = "Clear")
                                    }
                                }
                            }
                        }
                        if (state.filteredLocalApks.isEmpty()) {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                KerfEmptyState(
                                    title = "No APK files found",
                                    description = "No installers matched this filter in Download, Documents, or Android/media.",
                                    iconRes = R.drawable.ic_apk,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(state.filteredLocalApks, key = { it.path }) { item ->
                                    val selected = item.path in state.selectedLocalPaths
                                    val statusContainer = when (item.status) {
                                        ApkInstallStatus.ALREADY_INSTALLED,
                                        ApkInstallStatus.OLDER_STALE,
                                        -> semantic.savingsContainer
                                        ApkInstallStatus.CORRUPT -> MaterialTheme.colorScheme.errorContainer
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                    val statusContent = when (item.status) {
                                        ApkInstallStatus.ALREADY_INSTALLED,
                                        ApkInstallStatus.OLDER_STALE,
                                        -> semantic.savings
                                        ApkInstallStatus.CORRUPT -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    OutlinedCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { onToggleLocalSelection(item.path) },
                                        shape = MaterialTheme.shapes.medium,
                                        colors = CardDefaults.outlinedCardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        ),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Checkbox(
                                                checked = selected,
                                                onCheckedChange = { onToggleLocalSelection(item.path) },
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = item.appLabel,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                    MetricChip(
                                                        text = item.status.label,
                                                        containerColor = statusContainer,
                                                        contentColor = statusContent,
                                                    )
                                                }
                                                Text(
                                                    text = "${item.fileName} · ${ByteFormatter.formatDecimal(item.sizeBytes)}",
                                                    style = LocalKerfTypography.current.monoPath,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (item.versionName != null) {
                                                    Text(
                                                        text = "v${item.versionName} (${item.versionCode ?: 0})",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Row(
                                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    if (!item.packageName.isNullOrBlank() &&
                                                        item.status in setOf(
                                                            ApkInstallStatus.ALREADY_INSTALLED,
                                                            ApkInstallStatus.OLDER_STALE,
                                                            ApkInstallStatus.NEWER_UPDATE,
                                                        )
                                                    ) {
                                                        FilterChip(
                                                            selected = false,
                                                            onClick = {
                                                                onHandoff(
                                                                    io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenAppInspector(
                                                                        item.packageName,
                                                                    ),
                                                                )
                                                            },
                                                            label = { Text("Inspect manifest") },
                                                        )
                                                    }
                                                    FilterChip(
                                                        selected = false,
                                                        onClick = {
                                                            onHandoff(
                                                                io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenChecksumInspector(
                                                                    item.path,
                                                                ),
                                                            )
                                                        },
                                                        label = { Text("Verify SHA-256") },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                ApkManagerTab.EXPORT_INSTALLED -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchQueryChange,
                                placeholder = { Text(text = "Filter installed apps...") },
                                leadingIcon = {
                                    Icon(painter = painterResource(R.drawable.ic_search), contentDescription = null)
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Show system apps (${state.filteredInstalledApps.size})",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Switch(
                                    checked = state.showSystemApps,
                                    onCheckedChange = { onToggleSystemApps() },
                                )
                            }
                            state.lastExport?.let { exported ->
                                OutlinedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.outlinedCardColors(
                                        containerColor = semantic.savingsContainer.copy(alpha = 0.45f),
                                    ),
                                    border = BorderStroke(1.dp, semantic.savings.copy(alpha = 0.4f)),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (exported.isSplitBundle) {
                                                    "Split bundle exported"
                                                } else {
                                                    "APK exported"
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Text(
                                                text = "${File(exported.outputPath).name} · ${ByteFormatter.formatDecimal(exported.sizeBytes)}",
                                                style = LocalKerfTypography.current.monoPath,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val intent = FileShareHelper.buildShareIntent(
                                                    context = context,
                                                    files = listOf(File(exported.outputPath)),
                                                    title = "Share ${exported.appLabel}",
                                                )
                                                if (intent != null) {
                                                    context.startActivity(intent)
                                                } else {
                                                    Toast.makeText(context, "Unable to share exported file", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                        ) {
                                            Text(text = "Share")
                                        }
                                    }
                                }
                            }
                        }
                        if (state.isLoadingInstalled) {
                            Box(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                KerfLoadingState(label = "Loading installed apps")
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(state.filteredInstalledApps, key = { it.packageName }) { app ->
                                    val isExporting = state.exportingPackage == app.packageName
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
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_apk),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp),
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = app.appLabel,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "${app.packageName} · v${app.versionName ?: app.versionCode}",
                                                    style = LocalKerfTypography.current.monoPath,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text(
                                                        text = ByteFormatter.formatDecimal(app.totalSizeBytes),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    if (app.splitPaths.isNotEmpty()) {
                                                        MetricChip(text = "${app.splitPaths.size + 1} splits (.zip)")
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            OutlinedButton(
                                                onClick = { onExportApp(app) },
                                                enabled = state.exportingPackage == null,
                                            ) {
                                                Text(text = if (isExporting) "Saving..." else "Export")
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                                .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    onHandoff(
                                                        io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenAppInspector(app.packageName),
                                                    )
                                                },
                                                label = { Text("Inspect manifest") },
                                            )
                                            FilterChip(
                                                selected = false,
                                                onClick = {
                                                    onHandoff(
                                                        io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenChecksumInspector(app.sourcePath),
                                                    )
                                                },
                                                label = { Text("Verify SHA-256") },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (state.showConfirmTrashDialog) {
                AlertDialog(
                    onDismissRequest = onDismissTrashDialog,
                    title = { Text(text = "Move APKs to Trash?") },
                    text = {
                        Text(text = "Move ${state.selectedLocalPaths.size} installer file(s) to Trash? You can restore them for 30 days.")
                    },
                    confirmButton = {
                        Button(
                            onClick = onConfirmTrashSelected,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) {
                            Text(text = "Move to Trash")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = onDismissTrashDialog) {
                            Text(text = "Cancel")
                        }
                    },
                )
            }
        }
    }
}
