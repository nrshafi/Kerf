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
import io.github.nrshafi.kerf.core.shizuku.ShizukuState
import io.github.nrshafi.kerf.core.storage.ByteFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CacheCleanerScreen(
    state: CacheCleanerUiState,
    onBack: () -> Unit,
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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = "Cache cleaner") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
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
            if (state.shizukuState is ShizukuState.Ready && state.selectedItems.isNotEmpty()) {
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
