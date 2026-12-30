package io.github.nrshafi.kerf.tools.cache

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.shizuku.BlockedScanPath
import io.github.nrshafi.kerf.core.shizuku.MatchConfidence
import io.github.nrshafi.kerf.core.shizuku.ShizukuState
import io.github.nrshafi.kerf.core.storage.ByteFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CacheCleanerScreen(
    state: CacheCleanerUiState,
    onBack: () -> Unit,
    onTabChange: (CacheCleanerTab) -> Unit,
    onRefreshShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onTrimSystemCaches: () -> Unit,
    onScanPublicCaches: () -> Unit,
    onToggleAppSelection: (String) -> Unit,
    onSelectAll: () -> Unit,
    onSelectUninstalled: () -> Unit,
    onClearSelection: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRequestCleanSelected: () -> Unit,
    onDismissConfirmClean: () -> Unit,
    onConfirmCleanSelected: () -> Unit,
    onScanLeftovers: () -> Unit,
    onToggleLeftoverSelection: (String) -> Unit,
    onClearLeftoverSelection: () -> Unit,
    onRequestCleanLeftovers: () -> Unit,
    onDismissConfirmLeftovers: () -> Unit,
    onConfirmCleanLeftovers: () -> Unit,
    onOpenTrash: () -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onRefreshShizuku()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onStatusMessageShown()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = "Cache & leftovers") },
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
                    IconButton(onClick = onRefreshShizuku) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "Refresh Shizuku status",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (state.activeTab == CacheCleanerTab.APP_CACHES &&
                state.shizukuState is ShizukuState.Ready &&
                state.selectedItems.isNotEmpty()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Button(
                            onClick = onRequestCleanSelected,
                            enabled = !state.isDeletingApps,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Clean selected (${ByteFormatter.formatDecimal(state.selectedBytes)})",
                            )
                        }
                    }
                }
            } else if (state.activeTab == CacheCleanerTab.LEFTOVERS && state.selectedLeftovers.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Button(
                            onClick = onRequestCleanLeftovers,
                            enabled = !state.isCleaningLeftovers,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Remove selected (${state.selectedLeftovers.size} · ${ByteFormatter.formatDecimal(state.selectedLeftoverBytes)})",
                            )
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (tab in CacheCleanerTab.entries) {
                        FilterChip(
                            selected = state.activeTab == tab,
                            onClick = { onTabChange(tab) },
                            label = { Text(text = tab.label) },
                        )
                    }
                }
            }
            state.errorMessage?.let { error ->
                item {
                    KerfErrorCard(
                        title = "Cache cleaner error",
                        message = error,
                        onRetry = onRefreshShizuku,
                        retryLabel = "Refresh",
                    )
                }
            }

            if (state.activeTab == CacheCleanerTab.APP_CACHES) {
                if (state.shizukuState !is ShizukuState.Ready) {
                    item {
                        ShizukuOnboardingCard(
                            shizukuState = state.shizukuState,
                            onRefresh = onRefreshShizuku,
                            onAuthorize = onRequestShizukuPermission,
                            onOpenShizuku = {
                                onOpenShizukuApp()
                                Toast.makeText(context, "Start Shizuku or Sui, then return", Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                } else {
                    item {
                        SystemTrimHeroCard(
                            shizukuState = state.shizukuState,
                            isTrimming = state.isTrimmingSystem,
                            lastTrimMessage = state.lastTrimMessage,
                            onTrim = onTrimSystemCaches,
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Public app caches (Android/data)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            OutlinedButton(
                                onClick = onScanPublicCaches,
                                enabled = !state.isScanningApps && !state.isDeletingApps,
                            ) {
                                Text(text = if (state.isScanningApps) "Scanning..." else "Scan")
                            }
                        }
                    }

                    if (state.isScanningApps || state.isDeletingApps) {
                        item {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }

                    if (state.appCaches.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MetricChip(
                                    text = "Total: ${ByteFormatter.formatDecimal(state.totalCacheBytes)}",
                                )
                                if (state.uninstalledCount > 0) {
                                    MetricChip(
                                        text = "${state.uninstalledCount} uninstalled",
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }

                        item {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchQueryChange,
                                placeholder = { Text(text = "Filter by app name or package") },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_search),
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                },
                                trailingIcon = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { onSearchQueryChange("") }) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_close),
                                                contentDescription = "Clear search",
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                AssistChip(onClick = onSelectAll, label = { Text(text = "Select all") })
                                if (state.uninstalledCount > 0) {
                                    AssistChip(
                                        onClick = onSelectUninstalled,
                                        label = { Text(text = "Select uninstalled (${state.uninstalledCount})") },
                                    )
                                }
                                AssistChip(onClick = onClearSelection, label = { Text(text = "Clear") })
                            }
                        }

                        val displayed = state.filteredAppCaches
                        if (displayed.isEmpty()) {
                            item {
                                KerfEmptyState(
                                    title = "No matching apps",
                                    description = "No scanned cache entries match \"${state.searchQuery.trim()}\".",
                                    iconRes = R.drawable.ic_search,
                                )
                            }
                        } else {
                            items(items = displayed, key = { it.packageName }) { item ->
                                AppCacheRow(
                                    item = item,
                                    onToggle = { onToggleAppSelection(item.packageName) },
                                )
                            }
                        }
                    } else if (!state.isScanningApps) {
                        item {
                            KerfEmptyState(
                                title = "No cache scan yet",
                                description = "Tap Scan to inspect reclaimable cache and code_cache folders inside Android/data using your authorized Shizuku or Sui bridge.",
                                iconRes = R.drawable.ic_cache,
                            )
                        }
                    }
                }
            } else {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Uninstalled-app leftovers",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Android/data, obb, media, and top-level folders. Nothing is ever preselected.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onScanLeftovers,
                            enabled = !state.isScanningLeftovers && !state.isCleaningLeftovers,
                        ) {
                            Text(text = if (state.isScanningLeftovers) "Scanning..." else "Scan")
                        }
                    }
                }

                if (state.isScanningLeftovers || state.isCleaningLeftovers) {
                    item {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                if (state.blockedLeftoverPaths.isNotEmpty()) {
                    item {
                        BlockedPathsBanner(
                            blockedPaths = state.blockedLeftoverPaths,
                            shizukuState = state.shizukuState,
                            onAuthorize = onRequestShizukuPermission,
                            onOpenShizuku = {
                                onOpenShizukuApp()
                                Toast.makeText(context, "Start Shizuku or Sui, then return", Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                }

                if (state.leftovers.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MetricChip(
                                text = "Found: ${ByteFormatter.formatDecimal(state.totalLeftoverBytes)}",
                            )
                            MetricChip(text = "${state.leftovers.size} folder(s)")
                            if (state.selectedLeftovers.isNotEmpty()) {
                                AssistChip(
                                    onClick = onClearLeftoverSelection,
                                    label = { Text(text = "Clear") },
                                )
                            }
                        }
                    }

                    items(items = state.leftovers, key = { it.record.path }) { item ->
                        LeftoverFolderRow(
                            item = item,
                            onToggle = { onToggleLeftoverSelection(item.record.path) },
                        )
                    }
                } else if (!state.isScanningLeftovers) {
                    item {
                        KerfEmptyState(
                            title = if (state.hasScannedLeftovers) "No leftover folders found" else "No leftover scan yet",
                            description = if (state.hasScannedLeftovers) {
                                "Accessible storage locations look clean. Any blocked paths are listed above."
                            } else {
                                "Tap Scan to inspect Android/media, Android/obb, Android/data, and top-level folders for removed apps. Uncertain matches are always labeled."
                            },
                            iconRes = R.drawable.ic_folder,
                        )
                    }
                }
            }
        }
    }

    if (state.showConfirmCleanDialog) {
        AlertDialog(
            onDismissRequest = onDismissConfirmClean,
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = { Text(text = "Clean selected caches?") },
            text = {
                Text(
                    text = "Deletes contents inside cache and code_cache folders only for ${state.selectedItems.size} app(s) (${ByteFormatter.formatDecimal(state.selectedBytes)}). App data under files/ is never touched.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmCleanSelected,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = "Clean caches")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissConfirmClean) {
                    Text(text = "Cancel")
                }
            },
        )
    }

    if (state.showConfirmLeftoversDialog) {
        val trashCount = state.selectedTrashLeftoversCount
        val shizukuCount = state.selectedShizukuLeftoversCount
        val uncertainCount = state.selectedUncertainLeftoversCount
        val summaryLines = buildList {
            if (trashCount > 0) {
                add("$trashCount folder(s) will move to Kerf Trash (restorable for 30 days).")
            }
            if (shizukuCount > 0) {
                add("$shizukuCount restricted folder(s) will be deleted permanently via Shizuku.")
            }
            if (uncertainCount > 0) {
                add("Warning: $uncertainCount selected item(s) are uncertain matches. Confirm you no longer need their files.")
            }
        }
        AlertDialog(
            onDismissRequest = onDismissConfirmLeftovers,
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    tint = if (shizukuCount > 0 || uncertainCount > 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            },
            title = { Text(text = "Remove selected leftovers?") },
            text = {
                Text(
                    text = summaryLines.joinToString("\n\n") +
                        "\n\nTotal: ${ByteFormatter.formatDecimal(state.selectedLeftoverBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmCleanLeftovers,
                    colors = if (shizukuCount > 0) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    Text(text = if (shizukuCount > 0) "Remove" else "Move to Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissConfirmLeftovers) {
                    Text(text = "Cancel")
                }
            },
        )
    }
}

@Composable
private fun BlockedPathsBanner(
    blockedPaths: List<BlockedScanPath>,
    shizukuState: ShizukuState,
    onAuthorize: () -> Unit,
    onOpenShizuku: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Some paths were skipped",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            for (blocked in blockedPaths) {
                Text(
                    text = "${blocked.path}: ${blocked.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            when (shizukuState) {
                ShizukuState.PermissionRequired -> {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onAuthorize) {
                        Text(text = "Authorize Shizuku")
                    }
                }
                ShizukuState.NotRunning -> {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenShizuku) {
                        Text(text = "Open Shizuku")
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun LeftoverFolderRow(
    item: LeftoverFolderItem,
    onToggle: () -> Unit,
) {
    val record = item.record
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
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
                checked = item.selected,
                onCheckedChange = { onToggle() },
            )
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.folderName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetricChip(text = record.scope.label)
                    if (record.confidence == MatchConfidence.UNCERTAIN) {
                        MetricChip(
                            text = "Uncertain",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    if (record.requiresShizuku) {
                        MetricChip(
                            text = "Shizuku",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${record.fileCount} files · ${record.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = ByteFormatter.formatDecimal(record.sizeBytes),
                style = LocalKerfTypography.current.monoMetric,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
    }
}

@Composable
private fun ShizukuOnboardingCard(
    shizukuState: ShizukuState,
    onRefresh: () -> Unit,
    onAuthorize: () -> Unit,
    onOpenShizuku: () -> Unit,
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Optional Shizuku / Sui required",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            MetricChip(text = shizukuState.shortLabel)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Kerf never uses Accessibility automation. To run system-wide pm trim-caches and inspect Android/data/*/cache and code_cache on Android 14+, install Shizuku (or Sui on rooted devices), start it via Wireless Debugging, and authorize Kerf.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when (shizukuState) {
                    ShizukuState.PermissionRequired -> {
                        Button(onClick = onAuthorize) {
                            Text(text = "Authorize Shizuku")
                        }
                    }
                    ShizukuState.NotRunning -> {
                        Button(onClick = onOpenShizuku) {
                            Text(text = "Open Shizuku")
                        }
                    }
                    else -> {
                        OutlinedButton(onClick = onRefresh) {
                            Text(text = "Refresh status")
                        }
                    }
                }
                if (shizukuState == ShizukuState.PermissionRequired || shizukuState == ShizukuState.NotRunning) {
                    TextButton(onClick = onRefresh) {
                        Text(text = "Refresh")
                    }
                }
            }
        }
    }
}

@Composable
private fun SystemTrimHeroCard(
    shizukuState: ShizukuState.Ready,
    isTrimming: Boolean,
    lastTrimMessage: String?,
    onTrim: () -> Unit,
) {
    val semantic = LocalKerfColors.current
    val bridgeBadge = if (shizukuState.uid == 0) {
        "Sui / Root (uid 0)"
    } else {
        "Shizuku (uid ${shizukuState.uid})"
    }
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
                    text = "System-wide cache trim",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                MetricChip(
                    text = bridgeBadge,
                    containerColor = semantic.savingsContainer,
                    contentColor = semantic.savings,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Runs Android's built-in pm trim-caches command through ${if (shizukuState.uid == 0) "Sui / Root" else "Shizuku"} to reclaim disposable system and app caches.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (lastTrimMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                MetricChip(
                    text = lastTrimMessage,
                    containerColor = semantic.savingsContainer,
                    contentColor = semantic.savings,
                )
            }
            if (isTrimming) {
                Spacer(modifier = Modifier.height(10.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onTrim,
                enabled = !isTrimming,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (isTrimming) "Trimming caches..." else "Trim all app caches")
            }
        }
    }
}

@Composable
private fun AppCacheRow(
    item: AppCacheItem,
    onToggle: () -> Unit,
) {
    val iconBitmap = item.iconBitmap
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = item.selected,
                onCheckedChange = { onToggle() },
            )
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp),
                )
            } else {
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_apk),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!item.isInstalled) {
                        MetricChip(
                            text = "Uninstalled",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                Text(
                    text = "${item.packageName} · ${item.fileCount} files",
                    style = LocalKerfTypography.current.monoPath,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = ByteFormatter.formatDecimal(item.cacheBytes),
                style = LocalKerfTypography.current.monoMetric,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
    }
}
