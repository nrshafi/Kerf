package io.github.nrshafi.kerf.tools.treemap

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TreemapScreen(
    state: TreemapUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onRescan: () -> Unit,
    onCancelScan: () -> Unit,
    onTabChange: (TreemapViewTab) -> Unit,
    onSortOrderChange: (TreemapSortOrder) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onDrillInto: (StorageNode) -> Unit,
    onJumpToBreadcrumb: (String) -> Unit,
    onSelectFile: (StorageNode) -> Unit,
    onDismissFileDetail: () -> Unit,
    onRequestDelete: (StorageNode) -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onOpenTrash: () -> Unit,
    onStatusMessageShown: () -> Unit,
    onHandoff: (io.github.nrshafi.kerf.core.plugin.ToolHandoff) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var showSearch by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showSkippedDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val loadedStatus = (state as? TreemapUiState.Loaded)?.statusMessage
    LaunchedEffect(loadedStatus) {
        if (!loadedStatus.isNullOrBlank()) {
            snackbarHostState.showSnackbar(loadedStatus)
            onStatusMessageShown()
        }
    }

    val canGoUp = state is TreemapUiState.Loaded && state.breadcrumbPaths.size > 1
    val handleBack: () -> Unit = {
        when {
            showSearch -> {
                showSearch = false
                onSearchQueryChange("")
            }
            state is TreemapUiState.Loaded && state.breadcrumbPaths.size > 1 -> {
                onJumpToBreadcrumb(state.breadcrumbPaths[state.breadcrumbPaths.lastIndex - 1])
            }
            else -> onBack()
        }
    }

    androidx.activity.compose.BackHandler(enabled = showSearch || canGoUp, onBack = handleBack)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = "Storage treemap") },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = if (canGoUp || showSearch) "Up one folder" else "Back",
                        )
                    }
                },
                actions = {
                    if (state is TreemapUiState.Loaded) {
                        IconButton(
                            onClick = {
                                if (showSearch) {
                                    showSearch = false
                                    onSearchQueryChange("")
                                } else {
                                    showSearch = true
                                }
                            },
                        ) {
                            Icon(
                                painter = painterResource(if (showSearch) R.drawable.ic_close else R.drawable.ic_search),
                                contentDescription = if (showSearch) "Close search" else "Search items",
                            )
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_sort),
                                    contentDescription = "Sort order",
                                )
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                            ) {
                                TreemapSortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (state.sortOrder == order) "✓ ${order.label}" else order.label,
                                            )
                                        },
                                        onClick = {
                                            showSortMenu = false
                                            onSortOrderChange(order)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    IconButton(onClick = onOpenTrash) {
                        Icon(
                            painter = painterResource(R.drawable.ic_restore),
                            contentDescription = "Open Trash",
                        )
                    }
                    if (state is TreemapUiState.Loaded || state is TreemapUiState.Error || state is TreemapUiState.Idle) {
                        IconButton(onClick = onRescan) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = "Rescan storage",
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { contentPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            when (state) {
                TreemapUiState.NeedsPermission -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        PermissionBannerCard(
                            title = "All files access needed",
                            description = "Storage treemap walks folders on internal storage to map space usage accurately. Access stays strictly offline on your device.",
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

                TreemapUiState.Idle -> {
                    KerfEmptyState(
                        title = "Ready to inspect storage",
                        description = "Scan internal storage to visualize your largest folders and files.",
                        iconRes = R.drawable.ic_treemap,
                        actionLabel = "Scan storage",
                        onAction = onRescan,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                is TreemapUiState.Scanning -> {
                    KerfLoadingState(
                        label = "Scanning ${state.progress.scannedFiles} files (${ByteFormatter.formatDecimal(state.progress.scannedBytes)})",
                        detail = state.progress.currentDirName.ifBlank { "Internal" },
                        onCancel = onCancelScan,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                is TreemapUiState.Error -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        KerfErrorCard(
                            title = "Scan failed",
                            message = state.message,
                            onRetry = onRescan,
                        )
                    }
                }

                is TreemapUiState.Loaded -> {
                    val displayedItems = remember(
                        state.activeTab,
                        state.currentNode.children,
                        state.largestFiles,
                        state.searchQuery,
                        state.sortOrder,
                    ) {
                        val base = if (state.activeTab == TreemapViewTab.FOLDERS) {
                            state.currentNode.children
                        } else {
                            state.largestFiles
                        }
                        StorageInsights.filterAndSort(base, state.searchQuery, state.sortOrder)
                    }

                    Column(modifier = Modifier.fillMaxSize()) {
                        BreadcrumbBar(
                            root = state.root,
                            breadcrumbPaths = state.breadcrumbPaths,
                            skippedCount = state.skippedCount,
                            onJumpToBreadcrumb = onJumpToBreadcrumb,
                            onSkippedClick = { showSkippedDialog = true },
                        )

                        if (showSearch) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchQueryChange,
                                placeholder = { Text(text = "Filter by name...") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TreemapViewTab.entries.forEach { tab ->
                                FilterChip(
                                    selected = state.activeTab == tab,
                                    onClick = { onTabChange(tab) },
                                    label = { Text(text = tab.label) },
                                )
                            }
                        }

                        if (state.categoryBreakdown.isNotEmpty()) {
                            CategoryBreakdownBar(
                                slices = state.categoryBreakdown,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }

                        if (state.activeTab == TreemapViewTab.FOLDERS && state.currentNode.children.isNotEmpty() && !showSearch) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .height(260.dp),
                            ) {
                                val aspectRatio = if (maxHeight.value > 0f) {
                                    (maxWidth.value / maxHeight.value).coerceIn(0.6f, 3.0f)
                                } else {
                                    1.15f
                                }
                                val aspectBucket = (aspectRatio * 20f).toInt()
                                val responsiveRects = remember(
                                    state.currentNode.path,
                                    state.currentNode.sizeBytes,
                                    state.currentNode.children.size,
                                    aspectBucket,
                                ) {
                                    SquarifiedTreemapLayout.layout(
                                        children = state.currentNode.children,
                                        aspectRatioHint = aspectRatio,
                                    )
                                }
                                if (responsiveRects.isNotEmpty()) {
                                    InteractiveTreemapCanvas(
                                        rects = responsiveRects,
                                        onTileTap = { rect ->
                                            when {
                                                rect.node.isSyntheticOther -> {
                                                    val targetIndex = (SquarifiedTreemapLayout.DEFAULT_MAX_TILES - 1)
                                                        .coerceAtMost((displayedItems.size - 1).coerceAtLeast(0))
                                                    scope.launch { listState.animateScrollToItem(targetIndex) }
                                                }
                                                rect.node.isDirectory -> onDrillInto(rect.node)
                                                else -> onSelectFile(rect.node)
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val labelText = if (state.activeTab == TreemapViewTab.FOLDERS) {
                                "${displayedItems.size} items · ${state.currentNode.fileCount} files · ${state.sortOrder.label}"
                            } else {
                                "Top ${displayedItems.size} largest files · ${state.sortOrder.label}"
                            }
                            Text(
                                text = labelText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = ByteFormatter.formatDecimal(state.currentNode.sizeBytes),
                                style = LocalKerfTypography.current.monoMetric,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        if (displayedItems.isEmpty()) {
                            KerfEmptyState(
                                title = if (state.searchQuery.isNotBlank()) "No matches" else "Empty folder",
                                description = if (state.searchQuery.isNotBlank()) {
                                    "No items match \"${state.searchQuery}\"."
                                } else {
                                    "No readable files were found in this directory."
                                },
                                iconRes = R.drawable.ic_folder,
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 24.dp),
                            ) {
                                itemsIndexed(
                                    items = displayedItems,
                                    key = { _, item -> item.path },
                                ) { _, item ->
                                    StorageItemRow(
                                        node = item,
                                        parentBytes = state.currentNode.sizeBytes,
                                        showParentFolder = state.activeTab == TreemapViewTab.LARGEST_FILES,
                                        onClick = {
                                            if (item.isDirectory) onDrillInto(item) else onSelectFile(item)
                                        },
                                        onDeleteClick = { onRequestDelete(item) },
                                    )
                                }
                            }
                        }
                    }

                    state.selectedFile?.let { fileNode ->
                        FileDetailSheet(
                            node = fileNode,
                            onDismiss = onDismissFileDetail,
                            onOpen = { openWithFileProvider(context, fileNode) },
                            onShare = { shareWithFileProvider(context, fileNode) },
                            onCopyPath = { copyPathToClipboard(context, fileNode.path) },
                            onDelete = { onRequestDelete(fileNode) },
                            onHandoff = { handoff ->
                                onDismissFileDetail()
                                onHandoff(handoff)
                            },
                        )
                    }

                    state.pendingDeleteNode?.let { deleteNode ->
                        DeleteConfirmDialog(
                            node = deleteNode,
                            onDismiss = onDismissDelete,
                            onConfirm = onConfirmDelete,
                        )
                    }

                    if (showSkippedDialog) {
                        AlertDialog(
                            onDismissRequest = { showSkippedDialog = false },
                            title = { Text(text = "Skipped entries (${state.skippedCount})") },
                            text = {
                                Text(
                                    text = "Kerf skips symbolic links (to prevent loops and accidental deletions), hardlink duplicates (so disk space is not double-counted), and folders restricted by Android 11+ such as Android/data and Android/obb. Use the Shizuku Cache Cleaner tool to inspect reclaimable caches under Android/data.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = { showSkippedDialog = false }) {
                                    Text(text = "Got it")
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryBreakdownBar(
    slices: List<CategoryBreakdownSlice>,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalKerfColors.current
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            slices.forEach { slice ->
                val (_, accent) = categoryColors(slice.category, semantic)
                if (slice.fraction > 0.01f) {
                    Box(
                        modifier = Modifier
                            .weight(slice.fraction.coerceAtLeast(0.02f))
                            .fillMaxHeight()
                            .background(accent),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            slices.forEach { slice ->
                val (bg, fg) = categoryColors(slice.category, semantic)
                MetricChip(
                    text = "${slice.label} ${ByteFormatter.formatDecimal(slice.sizeBytes)}",
                    containerColor = bg,
                    contentColor = fg,
                )
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(
    root: StorageNode,
    breadcrumbPaths: List<String>,
    skippedCount: Int,
    onJumpToBreadcrumb: (String) -> Unit,
    onSkippedClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        breadcrumbPaths.forEachIndexed { index, path ->
            val label = if (index == 0) {
                root.name
            } else {
                path.substringAfterLast('/').ifBlank { path }
            }
            val isLast = index == breadcrumbPaths.lastIndex
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (isLast) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.clickable(enabled = !isLast) { onJumpToBreadcrumb(path) },
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isLast) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            if (!isLast) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (skippedCount > 0) {
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.clickable(onClick = onSkippedClick),
            ) {
                Text(
                    text = "$skippedCount skipped ⓘ",
                    style = LocalKerfTypography.current.monoPath,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun InteractiveTreemapCanvas(
    rects: List<TreemapRect>,
    onTileTap: (TreemapRect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalKerfColors.current
    val textMeasurer = rememberTextMeasurer()
    val containerColor = MaterialTheme.colorScheme.surfaceContainer

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp)
                .clip(MaterialTheme.shapes.small)
                .pointerInput(rects) {
                    detectTapGestures { offset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val nx = offset.x / w
                        val ny = offset.y / h
                        val hit = rects.firstOrNull { r ->
                            nx >= r.left && nx <= r.right && ny >= r.top && ny <= r.bottom
                        }
                        if (hit != null) {
                            onTileTap(hit)
                        }
                    }
                },
        ) {
            val insetPx = 2.dp.toPx()
            val radiusPx = 6.dp.toPx()
            val minLabelWidthPx = 64.dp.toPx()
            val minLabelHeightPx = 34.dp.toPx()
            val labelPadPx = 6.dp.toPx()

            for (rect in rects) {
                val category = TreemapClassifier.classify(rect.node)
                val (bg, fg) = categoryColors(category, semantic)

                val leftPx = rect.left * size.width + insetPx
                val topPx = rect.top * size.height + insetPx
                val rightPx = rect.right * size.width - insetPx
                val bottomPx = rect.bottom * size.height - insetPx
                val tileW = (rightPx - leftPx).coerceAtLeast(0f)
                val tileH = (bottomPx - topPx).coerceAtLeast(0f)
                if (tileW <= 1f || tileH <= 1f) continue

                drawRoundRect(
                    color = bg,
                    topLeft = Offset(leftPx, topPx),
                    size = Size(tileW, tileH),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                )

                if (tileW >= minLabelWidthPx && tileH >= minLabelHeightPx) {
                    val maxTextW = (tileW - labelPadPx * 2f).toInt().coerceAtLeast(1)
                    val titleResult = textMeasurer.measure(
                        text = rect.node.name,
                        style = TextStyle(
                            color = fg,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = maxTextW),
                    )
                    drawText(
                        textLayoutResult = titleResult,
                        topLeft = Offset(leftPx + labelPadPx, topPx + labelPadPx),
                    )
                    val sizeResult = textMeasurer.measure(
                        text = ByteFormatter.formatDecimal(rect.node.sizeBytes),
                        style = TextStyle(
                            color = fg.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = maxTextW),
                    )
                    val secondY = topPx + labelPadPx + titleResult.size.height + 1.dp.toPx()
                    if (secondY + sizeResult.size.height <= bottomPx - 2.dp.toPx()) {
                        drawText(
                            textLayoutResult = sizeResult,
                            topLeft = Offset(leftPx + labelPadPx, secondY),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageItemRow(
    node: StorageNode,
    parentBytes: Long,
    showParentFolder: Boolean,
    onClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val semantic = LocalKerfColors.current
    val category = TreemapClassifier.classify(node)
    val (tintBg, tintFg) = categoryColors(category, semantic)
    val iconRes = when (category) {
        TreemapCategory.DIRECTORY -> R.drawable.ic_folder
        TreemapCategory.VIDEO -> R.drawable.ic_video
        TreemapCategory.IMAGE -> R.drawable.ic_image
        TreemapCategory.AUDIO -> R.drawable.ic_audio
        TreemapCategory.ARCHIVE_APK -> if (node.extension == "apk") R.drawable.ic_apk else R.drawable.ic_archive
        TreemapCategory.OTHER -> R.drawable.ic_file
    }
    val fraction = if (parentBytes > 0L) {
        (node.sizeBytes.toDouble() / parentBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    val percent = (fraction * 100f).toInt()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = tintBg,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = tintFg,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = node.name,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = when {
                showParentFolder -> node.path.substringBeforeLast('/').substringAfterLast('/').ifBlank { "Internal" } + " · $percent%"
                node.isDirectory -> "${node.fileCount} files · $percent%"
                else -> "${node.extension.uppercase().ifBlank { "FILE" }} · $percent%"
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceAtLeast(0.02f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(tintFg.copy(alpha = 0.72f)),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = ByteFormatter.formatDecimal(node.sizeBytes),
            style = LocalKerfTypography.current.monoMetric,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(end = 4.dp),
        )
        IconButton(onClick = onDeleteClick) {
            Icon(
                painter = painterResource(R.drawable.ic_delete),
                contentDescription = "Delete ${node.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileDetailSheet(
    node: StorageNode,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCopyPath: () -> Unit,
    onDelete: () -> Unit,
    onHandoff: (io.github.nrshafi.kerf.core.plugin.ToolHandoff) -> Unit,
) {
    val formatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
    val category = TreemapClassifier.classify(node)
    val isMedia = category == TreemapCategory.IMAGE ||
        category == TreemapCategory.VIDEO ||
        category == TreemapCategory.AUDIO
    val isImage = io.github.nrshafi.kerf.core.storage.FileShareHelper.isImageFileName(node.name)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = node.name,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedCard(
                shape = MaterialTheme.shapes.small,
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = node.path,
                        style = LocalKerfTypography.current.monoPath,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "${ByteFormatter.formatDecimal(node.sizeBytes)} (${ByteFormatter.formatExactBytes(node.sizeBytes)})",
                        style = LocalKerfTypography.current.monoMetric,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (node.lastModifiedMillis > 0L) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Modified ${formatter.format(Date(node.lastModifiedMillis))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isMedia) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            onHandoff(io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenMediaConvert(listOf(node.path)))
                        },
                        label = { Text("Compress / Scrub") },
                    )
                }
                if (isImage) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            onHandoff(io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenExifEdit(listOf(node.path)))
                        },
                        label = { Text("Edit EXIF") },
                    )
                }
                FilterChip(
                    selected = false,
                    onClick = {
                        onHandoff(io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenChecksumInspector(node.path))
                    },
                    label = { Text("Verify checksum") },
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_share),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Share")
                }
                OutlinedButton(
                    onClick = onCopyPath,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Copy path")
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onOpen,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_open),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Open")
                }
                Button(
                    onClick = onDelete,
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
                    Text(text = "Delete")
                }
            }
        }
    }
}

@Composable
private fun DeleteConfirmDialog(
    node: StorageNode,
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
        title = {
            Text(text = if (node.isDirectory) "Move folder to Trash?" else "Move file to Trash?")
        },
        text = {
            Column {
                Text(
                    text = if (node.isDirectory) {
                        "Moves ${node.fileCount} files totaling ${ByteFormatter.formatDecimal(node.sizeBytes)} to Kerf Trash. You can restore them for 30 days."
                    } else {
                        "Moves ${ByteFormatter.formatDecimal(node.sizeBytes)} (${ByteFormatter.formatExactBytes(node.sizeBytes)}) to Kerf Trash. You can restore it for 30 days."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = node.path,
                    style = LocalKerfTypography.current.monoPath,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text(text = "Move to Trash")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}

private fun categoryColors(
    category: TreemapCategory,
    semantic: io.github.nrshafi.kerf.core.designsystem.KerfSemanticColors,
): Pair<Color, Color> = when (category) {
    TreemapCategory.DIRECTORY -> semantic.treemapDirectoryContainer to semantic.treemapDirectoryContent
    TreemapCategory.VIDEO -> semantic.treemapVideoContainer to semantic.treemapVideoContent
    TreemapCategory.IMAGE -> semantic.treemapImageContainer to semantic.treemapImageContent
    TreemapCategory.AUDIO -> semantic.treemapAudioContainer to semantic.treemapAudioContent
    TreemapCategory.ARCHIVE_APK -> semantic.treemapArchiveContainer to semantic.treemapArchiveContent
    TreemapCategory.OTHER -> semantic.treemapOtherContainer to semantic.treemapOtherContent
}

private fun openWithFileProvider(context: Context, node: StorageNode) {
    val file = File(node.path)
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(node.extension.lowercase())
            ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app found to open this file type", Toast.LENGTH_SHORT).show()
    } catch (_: IllegalArgumentException) {
        Toast.makeText(context, "Unable to share this path with another app", Toast.LENGTH_SHORT).show()
    }
}

private fun shareWithFileProvider(context: Context, node: StorageNode) {
    val file = File(node.path)
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(node.extension.lowercase())
            ?: "*/*"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${node.name}"))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app found to share this file", Toast.LENGTH_SHORT).show()
    } catch (_: IllegalArgumentException) {
        Toast.makeText(context, "Unable to share this path with another app", Toast.LENGTH_SHORT).show()
    }
}

private fun copyPathToClipboard(context: Context, path: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("File path", path))
    Toast.makeText(context, "Path copied", Toast.LENGTH_SHORT).show()
}
