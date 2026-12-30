package io.github.nrshafi.kerf.tools.whatsapp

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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsAppScreen(
    state: WhatsAppUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onRescan: () -> Unit,
    onCancelScan: () -> Unit,
    onAccountFilterChange: (WhatsAppAccount?) -> Unit,
    onTabChange: (WhatsAppCleanupTab) -> Unit,
    onLargeVideoThresholdChange: (Int) -> Unit,
    onAgeBucketFilterChange: (WhatsAppAgeBucket?) -> Unit,
    onToggleItem: (String) -> Unit,
    onSelectVisible: () -> Unit,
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

    val statusMessage = (state as? WhatsAppUiState.Loaded)?.statusMessage
    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            val result = snackbarHostState.showSnackbar(
                message = statusMessage,
                actionLabel = "Trash",
            )
            if (result == SnackbarResult.ActionPerformed) {
                onOpenTrash()
            }
            onStatusMessageShown()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_whatsapp_title)) },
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
                    if (state !is WhatsAppUiState.Scanning) {
                        IconButton(onClick = onRescan) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = "Rescan WhatsApp media",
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
            if (state is WhatsAppUiState.Loaded && state.selectedPaths.isNotEmpty()) {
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
                                text = "${state.selectedPaths.size} item(s) selected",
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
            WhatsAppUiState.NeedsPermission -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(16.dp),
                ) {
                    PermissionBannerCard(
                        title = "All files access needed",
                        description = "WhatsApp cleanup inspects Android/media/com.whatsapp and WhatsApp Business media folders locally.",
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
            WhatsAppUiState.Idle -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    KerfEmptyState(
                        title = "Scan WhatsApp media",
                        description = "Review sent copies, large videos, voice notes, and old files across WhatsApp and WhatsApp Business.",
                        iconRes = R.drawable.ic_chat_clean,
                        actionLabel = "Start scan",
                        onAction = onRescan,
                    )
                }
            }
            is WhatsAppUiState.Scanning -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    KerfLoadingState(
                        label = "Scanning WhatsApp media",
                        detail = "${state.scannedFiles} files · ${state.currentFolder}",
                        onCancel = onCancelScan,
                    )
                }
            }
            is WhatsAppUiState.Error -> {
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
            is WhatsAppUiState.Loaded -> {
                if (state.scannedRoots.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        KerfEmptyState(
                            title = "No WhatsApp folders found",
                            description = "Checked Android/media/com.whatsapp, WhatsApp/Media, Android/media/com.whatsapp.w4b, and WhatsApp Business/Media.",
                            iconRes = R.drawable.ic_chat_clean,
                            actionLabel = "Scan again",
                            onAction = onRescan,
                        )
                    }
                } else {
                    val visible = state.visibleItems
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            WhatsAppSummaryCard(
                                detectedAccounts = state.detectedAccounts,
                                totalItems = state.allItems.size,
                                totalBytes = state.totalBytes,
                                skippedCount = state.skippedCount,
                            )
                        }
                        if (state.detectedAccounts.size > 1) {
                            item {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilterChip(
                                        selected = state.accountFilter == null,
                                        onClick = { onAccountFilterChange(null) },
                                        label = { Text(text = "All accounts") },
                                    )
                                    WhatsAppAccount.entries
                                        .filter { it in state.detectedAccounts }
                                        .forEach { account ->
                                            FilterChip(
                                                selected = state.accountFilter == account,
                                                onClick = { onAccountFilterChange(account) },
                                                label = { Text(text = account.label) },
                                            )
                                        }
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                WhatsAppCleanupTab.entries.forEach { tab ->
                                    FilterChip(
                                        selected = state.activeTab == tab,
                                        onClick = { onTabChange(tab) },
                                        label = { Text(text = tab.label) },
                                    )
                                }
                            }
                        }
                        if (state.activeTab == WhatsAppCleanupTab.LARGE_VIDEOS) {
                            item {
                                val currentMb = (state.largeVideoMinBytes / (1024L * 1024L)).toInt()
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    WhatsAppCleanupFilters.videoSizeThresholdsMb.forEach { mb ->
                                        FilterChip(
                                            selected = currentMb == mb,
                                            onClick = { onLargeVideoThresholdChange(mb) },
                                            label = { Text(text = "≥ $mb MB") },
                                        )
                                    }
                                }
                            }
                        }
                        if (state.activeTab == WhatsAppCleanupTab.BY_AGE) {
                            item {
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilterChip(
                                        selected = state.ageBucketFilter == null,
                                        onClick = { onAgeBucketFilterChange(null) },
                                        label = { Text(text = "All ages") },
                                    )
                                    WhatsAppAgeBucket.entries.forEach { bucket ->
                                        FilterChip(
                                            selected = state.ageBucketFilter == bucket,
                                            onClick = { onAgeBucketFilterChange(bucket) },
                                            label = { Text(text = bucket.label) },
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${visible.size} file(s) · ${ByteFormatter.formatDecimal(visible.sumOf { it.sizeBytes })}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (visible.isNotEmpty()) {
                                        TextButton(onClick = onSelectVisible, enabled = !state.isMovingToTrash) {
                                            Text(text = "Select visible")
                                        }
                                    }
                                    if (state.selectedPaths.isNotEmpty()) {
                                        TextButton(onClick = onClearSelection, enabled = !state.isMovingToTrash) {
                                            Text(text = "Clear")
                                        }
                                    }
                                }
                            }
                        }
                        if (state.isMovingToTrash) {
                            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
                        }
                        if (visible.isEmpty()) {
                            item {
                                KerfEmptyState(
                                    title = "Nothing in this view",
                                    description = "Try another tab, lower the video size threshold, or switch account filter.",
                                    iconRes = R.drawable.ic_check,
                                )
                            }
                        } else {
                            items(items = visible, key = { it.path }) { item ->
                                WhatsAppItemRow(
                                    item = item,
                                    selected = item.path in state.selectedPaths,
                                    enabled = !state.isMovingToTrash,
                                    onToggle = { onToggleItem(item.path) },
                                )
                            }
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
                        title = { Text(text = "Move WhatsApp media to Trash?") },
                        text = {
                            Text(
                                text = "Moves ${state.selectedPaths.size} file(s) totaling ${ByteFormatter.formatDecimal(state.selectedBytes)} to Kerf Trash. You can restore them for 30 days.",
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
private fun WhatsAppSummaryCard(
    detectedAccounts: Set<WhatsAppAccount>,
    totalItems: Int,
    totalBytes: Long,
    skippedCount: Int,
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
            Text(
                text = ByteFormatter.formatDecimal(totalBytes),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "$totalItems media file(s) across ${detectedAccounts.joinToString { it.label }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Nothing is preselected. .nomedia markers are preserved ($skippedCount skipped).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WhatsAppItemRow(
    item: WhatsAppMediaItem,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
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
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetricChip(text = item.account.label)
                    MetricChip(text = if (item.isSentCopy) "${item.folderCategory}/Sent" else item.folderCategory)
                    MetricChip(text = item.ageBucket.label)
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = ByteFormatter.formatDecimal(item.sizeBytes),
                style = LocalKerfTypography.current.monoMetric,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
