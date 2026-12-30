package io.github.nrshafi.kerf.tools.neardupes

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
fun NearDuplicatesScreen(
    state: NearDuplicatesUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onRescan: () -> Unit,
    onCancelScan: () -> Unit,
    onPresetChange: (NearDupeFolderPreset) -> Unit,
    onSensitivityChange: (SimilaritySensitivity) -> Unit,
    onTogglePhoto: (String) -> Unit,
    onSelectKeepBest: () -> Unit,
    onSelectKeepNewest: () -> Unit,
    onClearSelection: () -> Unit,
    onRequestMoveToTrash: () -> Unit,
    onDismissConfirm: () -> Unit,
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

    val statusMessage = (state as? NearDuplicatesUiState.Ready)?.statusMessage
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
                title = { Text(text = stringResource(R.string.tool_near_dupes_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    if (state is NearDuplicatesUiState.Ready) {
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
            if (state is NearDuplicatesUiState.Ready && state.selectedPaths.isNotEmpty()) {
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
                is NearDuplicatesUiState.NeedsPermission -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PermissionBannerCard(
                            title = "All files access needed",
                            description = "Grant All files access so Kerf can compute offline 64-bit perceptual dHashes across local photo folders.",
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

                is NearDuplicatesUiState.Scanning -> {
                    KerfLoadingState(
                        label = "Hashing photos locally (dHash)",
                        detail = "${state.hashedCount} / ${state.totalDiscovered}",
                        onCancel = onCancelScan,
                    )
                }

                is NearDuplicatesUiState.Error -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        KerfErrorCard(
                            title = "Scan failed",
                            message = state.message,
                            onRetry = onRescan,
                        )
                    }
                }

                is NearDuplicatesUiState.Ready -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                NearDupeFolderPreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = state.preset == preset,
                                        onClick = { onPresetChange(preset) },
                                        label = { Text(preset.label) },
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
                                SimilaritySensitivity.entries.forEach { sensitivity ->
                                    FilterChip(
                                        selected = state.sensitivity == sensitivity,
                                        onClick = { onSensitivityChange(sensitivity) },
                                        label = { Text(sensitivity.label) },
                                    )
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MetricChip(text = "${state.groups.size} clusters")
                                MetricChip(text = ByteFormatter.formatDecimal(state.totalReclaimableBytes))
                                if (state.truncated) {
                                    MetricChip(text = "Cap reached")
                                }
                            }
                        }

                        if (state.groups.isNotEmpty()) {
                            item {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = onSelectKeepBest) { Text("Keep best") }
                                    TextButton(onClick = onSelectKeepNewest) { Text("Keep newest") }
                                    TextButton(onClick = onClearSelection) { Text("Clear") }
                                }
                            }
                        }

                        if (state.groups.isEmpty()) {
                            item {
                                KerfEmptyState(
                                    title = "No similar photos found",
                                    description = "Try Loose sensitivity or choose another folder preset.",
                                    iconRes = R.drawable.ic_near_dupes,
                                    actionLabel = "Rescan",
                                    onAction = onRescan,
                                )
                            }
                        } else {
                            items(state.groups, key = { it.groupId }) { group ->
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
                                                text = "${group.photos.size} similar photos",
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                MetricChip(text = "dist ≤ ${group.maxPairDistance}")
                                                MetricChip(text = ByteFormatter.formatDecimal(group.reclaimableBytes))
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        group.photos.forEachIndexed { idx, photo ->
                                            if (idx > 0) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(vertical = 4.dp),
                                                    color = MaterialTheme.colorScheme.outlineVariant,
                                                )
                                            }
                                            val selected = photo.path in state.selectedPaths
                                            val allowed = NearDuplicateSelectionGuard.canSelect(
                                                group,
                                                state.selectedPaths,
                                                photo.path,
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable(enabled = allowed) { onTogglePhoto(photo.path) }
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Checkbox(
                                                    checked = selected,
                                                    enabled = allowed,
                                                    onCheckedChange = { onTogglePhoto(photo.path) },
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = photo.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = photo.parentDisplay,
                                                        style = LocalKerfTypography.current.monoPath,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        MetricChip(text = "${photo.width}×${photo.height}")
                                                        MetricChip(text = ByteFormatter.formatDecimal(photo.sizeBytes))
                                                        if (!allowed && !selected) {
                                                            MetricChip(
                                                                text = "Kept",
                                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            )
                                                        } else if (idx == 0) {
                                                            MetricChip(text = "Best")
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

                    if (state.showConfirmDialog) {
                        AlertDialog(
                            onDismissRequest = onDismissConfirm,
                            title = { Text("Move similar photos to Trash?") },
                            text = {
                                Text(
                                    "${state.selectedPaths.size} photo(s) totaling ${ByteFormatter.formatDecimal(state.selectedBytes)} will move to .KerfTrash. At least one copy in every cluster stays kept.",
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
