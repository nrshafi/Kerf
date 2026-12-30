package io.github.nrshafi.kerf.tools.swipe

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeScreen(
    state: SwipeUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onRescan: () -> Unit,
    onSelectPreset: (SwipePhotoPreset) -> Unit,
    onDismissCustomFolderDialog: () -> Unit,
    onApplyCustomFolder: (String) -> Unit,
    onSwipeLeftTrash: () -> Unit,
    onSwipeRightKeep: () -> Unit,
    onUndo: () -> Unit,
    onOpenSummary: () -> Unit,
    onCloseSummary: () -> Unit,
    onUnmarkFromSummary: (String) -> Unit,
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

    val statusMessage = (state as? SwipeUiState.Reviewing)?.statusMessage
    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            val result = snackbarHostState.showSnackbar(message = statusMessage, actionLabel = "Trash")
            if (result == SnackbarResult.ActionPerformed) onOpenTrash()
            onStatusMessageShown()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_swipe_title)) },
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
                    IconButton(onClick = onRescan) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "Rescan photos",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (state is SwipeUiState.Reviewing && !state.showSummary && state.session.markedForTrash.isNotEmpty()) {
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
                                text = "${state.session.markedForTrash.size} staged for Trash",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Nothing moves until you confirm",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Button(onClick = onOpenSummary) {
                            Text(text = "Review (${ByteFormatter.formatDecimal(state.session.markedTrashBytes)})")
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        when (state) {
            SwipeUiState.NeedsPermission -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(16.dp),
                ) {
                    PermissionBannerCard(
                        title = "All files access needed",
                        description = "Swipe photos reviews your Camera, Screenshots, Downloads, or custom folders and stages deletions for Trash.",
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
            is SwipeUiState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    KerfLoadingState(label = "Loading ${state.presetLabel}")
                }
            }
            is SwipeUiState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding)
                        .padding(16.dp),
                ) {
                    KerfErrorCard(
                        title = "Unable to scan photos",
                        message = state.message,
                        onRetry = onRescan,
                    )
                }
            }
            is SwipeUiState.Reviewing -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(contentPadding),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SwipePhotoPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = state.preset == preset,
                                onClick = { onSelectPreset(preset) },
                                label = { Text(text = preset.label) },
                            )
                        }
                    }

                    if (state.showSummary) {
                        SwipeSummaryView(
                            session = state.session,
                            isCommitting = state.isCommitting,
                            onUnmark = onUnmarkFromSummary,
                            onBackToSwiping = onCloseSummary,
                            onConfirmMoveToTrash = onConfirmMoveToTrash,
                            modifier = Modifier.weight(1f),
                        )
                    } else if (state.session.items.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            KerfEmptyState(
                                title = "No photos in ${state.preset.label}",
                                description = "Try another preset or pick a custom folder.",
                                iconRes = R.drawable.ic_swipe_photos,
                            )
                        }
                    } else if (state.session.isFinished) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            KerfEmptyState(
                                title = "All caught up",
                                description = "Reviewed ${state.session.items.size} photo(s) · Kept ${state.session.keptCount} · Marked ${state.session.markedForTrash.size} for Trash.",
                                iconRes = R.drawable.ic_check,
                                actionLabel = if (state.session.markedForTrash.isNotEmpty()) "Review Trash list" else "Scan again",
                                onAction = if (state.session.markedForTrash.isNotEmpty()) onOpenSummary else onRescan,
                            )
                        }
                    } else {
                        val currentItem = state.session.currentItem
                        if (currentItem != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${state.session.reviewedCount + 1} / ${state.session.items.size}",
                                    style = LocalKerfTypography.current.monoMetric,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                MetricChip(text = ByteFormatter.formatDecimal(currentItem.sizeBytes))
                            }
                            LinearProgressIndicator(
                                progress = {
                                    (state.session.reviewedCount.toFloat() / state.session.items.size.coerceAtLeast(1).toFloat())
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            SwipeablePhotoCard(
                                item = currentItem,
                                preview = state.currentPreview,
                                onSwipeLeft = onSwipeLeftTrash,
                                onSwipeRight = onSwipeRightKeep,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 16.dp),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    onClick = onSwipeLeftTrash,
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
                                    Text(text = "Trash")
                                }
                                OutlinedButton(
                                    onClick = onUndo,
                                    enabled = state.session.canUndo,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_undo),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Undo")
                                }
                                Button(onClick = onSwipeRightKeep) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Keep")
                                }
                            }
                        }
                    }
                }

                if (state.showCustomFolderDialog) {
                    CustomFolderDialog(
                        initialPath = state.customFolderPath,
                        onDismiss = onDismissCustomFolderDialog,
                        onApply = onApplyCustomFolder,
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeablePhotoCard(
    item: SwipePhotoItem,
    preview: ImageBitmap?,
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val offsetX = remember(item.path) { Animatable(0f) }
    val thresholdPx = with(LocalDensity.current) { 110.dp.toPx() }
    val semantic = LocalKerfColors.current

    OutlinedCard(
        modifier = modifier
            .offset { IntOffset(offsetX.value.roundToInt(), 0) }
            .rotate((offsetX.value / 45f).coerceIn(-12f, 12f))
            .pointerInput(item.path) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val dx = offsetX.value
                        scope.launch {
                            when {
                                dx <= -thresholdPx -> {
                                    offsetX.animateTo(-900f, tween(160))
                                    onSwipeLeft()
                                }
                                dx >= thresholdPx -> {
                                    offsetX.animateTo(900f, tween(160))
                                    onSwipeRight()
                                }
                                else -> offsetX.animateTo(0f, tween(160))
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { offsetX.animateTo(0f, tween(160)) }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        scope.launch { offsetX.snapTo(offsetX.value + dragAmount) }
                    },
                )
            },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (preview != null) {
                Image(
                    bitmap = preview,
                    contentDescription = item.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_image),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }

            if (offsetX.value < -30f) {
                MetricChip(
                    text = "TRASH",
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp),
                )
            } else if (offsetX.value > 30f) {
                MetricChip(
                    text = "KEEP",
                    containerColor = semantic.savingsContainer,
                    contentColor = semantic.savings,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp),
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.parentPath,
                        style = LocalKerfTypography.current.monoPath,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SwipeSummaryView(
    session: SwipeSessionState,
    isCommitting: Boolean,
    onUnmark: (String) -> Unit,
    onBackToSwiping: () -> Unit,
    onConfirmMoveToTrash: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
                        Text(
                            text = "Confirm ${session.markedForTrash.size} photo(s) for Trash",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Total: ${ByteFormatter.formatDecimal(session.markedTrashBytes)}. Nothing has moved yet. Items remain restorable for 30 days.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (isCommitting) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }
            items(items = session.markedForTrash, key = { it.path }) { item ->
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${ByteFormatter.formatDecimal(item.sizeBytes)} · ${item.parentPath}",
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(
                            onClick = { onUnmark(item.path) },
                            enabled = !isCommitting,
                        ) {
                            Text(text = "Keep")
                        }
                    }
                }
            }
        }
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
            ) {
                OutlinedButton(
                    onClick = onBackToSwiping,
                    enabled = !isCommitting,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Back")
                }
                Button(
                    onClick = onConfirmMoveToTrash,
                    enabled = !isCommitting && session.markedForTrash.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Move to Trash")
                }
            }
        }
    }
}

@Composable
private fun CustomFolderDialog(
    initialPath: String,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit,
) {
    var input by remember { mutableStateOf(initialPath.ifBlank { "Pictures/Telegram" }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Custom photo folder") },
        text = {
            Column {
                Text(
                    text = "Enter a folder path relative to internal storage (e.g., DCIM/Restored or Pictures/Telegram).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(text = "Folder path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(input) },
                enabled = input.trim().isNotEmpty(),
            ) {
                Text(text = "Scan folder")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}
