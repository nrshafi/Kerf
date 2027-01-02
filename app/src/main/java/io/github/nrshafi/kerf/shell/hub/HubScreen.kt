package io.github.nrshafi.kerf.shell.hub

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.plugin.KerfTool
import io.github.nrshafi.kerf.core.plugin.QuickLaunchEntry
import io.github.nrshafi.kerf.core.plugin.ToolCategory
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.ExternalStorageStats

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HubScreen(
    state: HubUiState,
    onResume: () -> Unit,
    onToolClick: (KerfTool) -> Unit,
    onStorageSummaryClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onToggleEditMode: () -> Unit,
    onToggleCompactMode: () -> Unit,
    onMoveTool: (String, Int) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onTogglePinStart: (String) -> Unit,
    onSelectCategory: (ToolCategory?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var showSearch by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(text = if (state.isEditMode) "Edit hub" else "Kerf")
                },
                actions = {
                    if (!state.isEditMode) {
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
                                painter = painterResource(
                                    if (showSearch) R.drawable.ic_close else R.drawable.ic_search,
                                ),
                                contentDescription = if (showSearch) "Close search" else "Search tools",
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            if (!state.isEditMode) showSearch = false
                            onToggleEditMode()
                        },
                    ) {
                        Icon(
                            painter = painterResource(
                                if (state.isEditMode) R.drawable.ic_check else R.drawable.ic_edit,
                            ),
                            contentDescription = if (state.isEditMode) "Done editing" else "Edit hub",
                        )
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = "Settings",
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { contentPadding ->
        AnimatedContent(
            targetState = state.isEditMode,
            transitionSpec = {
                fadeIn(animationSpec = tween(durationMillis = 160)) togetherWith
                    fadeOut(animationSpec = tween(durationMillis = 120))
            },
            label = "HubModeTransition",
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) { editMode ->
            if (!editMode) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 164.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (state.compactMode) 8.dp else 12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (showSearch || state.searchQuery.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchQueryChange,
                                placeholder = { Text(text = "Search tools or keywords (exif, pdf, cpu...)") },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_search),
                                        contentDescription = null,
                                    )
                                },
                                trailingIcon = if (state.searchQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { onSearchQueryChange("") }) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_close),
                                                contentDescription = "Clear search",
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        StorageSummaryCard(
                            stats = state.storageStats,
                            onClick = onStorageSummaryClick,
                        )
                    }
                    if (state.searchQuery.isBlank() && state.quickLaunchTools.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            QuickLaunchStrip(
                                entries = state.quickLaunchTools,
                                onToolClick = onToolClick,
                            )
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = state.selectedCategory == null,
                                    onClick = { onSelectCategory(null) },
                                    label = { Text(text = "All (${state.visibleTools.size})") },
                                )
                                ToolCategory.entries.forEach { category ->
                                    val count = state.visibleTools.count { it.category == category }
                                    if (count > 0) {
                                        FilterChip(
                                            selected = state.selectedCategory == category,
                                            onClick = { onSelectCategory(category) },
                                            label = { Text(text = "${category.label} ($count)") },
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = onToggleCompactMode) {
                                Icon(
                                    painter = painterResource(
                                        if (state.compactMode) R.drawable.ic_grid else R.drawable.ic_list,
                                    ),
                                    contentDescription = if (state.compactMode) {
                                        "Switch to grid view"
                                    } else {
                                        "Switch to compact list view"
                                    },
                                )
                            }
                        }
                    }
                    if (state.filteredVisibleTools.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            KerfEmptyState(
                                title = "No matching tools",
                                description = "Try clearing your search or switching category.",
                                iconRes = R.drawable.ic_search,
                                actionLabel = "Clear filters",
                                onAction = {
                                    onSearchQueryChange("")
                                    onSelectCategory(null)
                                    showSearch = false
                                },
                            )
                        }
                    } else if (state.compactMode) {
                        items(
                            items = state.filteredVisibleTools,
                            key = { it.id },
                            span = { GridItemSpan(maxLineSpan) },
                        ) { tool ->
                            CompactToolRow(
                                tool = tool,
                                isPinnedStart = tool.id == state.pinnedStartToolId,
                                onClick = { onToolClick(tool) },
                            )
                        }
                    } else {
                        items(
                            items = state.filteredVisibleTools,
                            key = { it.id },
                        ) { tool ->
                            ToolHubCard(
                                tool = tool,
                                isPinnedStart = tool.id == state.pinnedStartToolId,
                                onClick = { onToolClick(tool) },
                            )
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        Text(
                            text = "Reorder tools, hide unused cards, or pin one tool to open at launch. At least one tool stays visible.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    itemsIndexed(
                        items = state.orderedAllTools,
                        key = { _, tool -> tool.id },
                    ) { index, tool ->
                        val isVisible = tool.id !in state.hiddenToolIds
                        val isPinned = tool.id == state.pinnedStartToolId
                        EditToolRow(
                            tool = tool,
                            isVisible = isVisible,
                            isPinnedStart = isPinned,
                            canMoveUp = index > 0,
                            canMoveDown = index < state.orderedAllTools.lastIndex,
                            canHide = isVisible && state.canHideMoreTools,
                            onMoveUp = { onMoveTool(tool.id, -1) },
                            onMoveDown = { onMoveTool(tool.id, 1) },
                            onToggleVisibility = { onToggleVisibility(tool.id) },
                            onTogglePinStart = { onTogglePinStart(tool.id) },
                        )
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun StorageSummaryCard(
    stats: ExternalStorageStats,
    onClick: () -> Unit,
) {
    val mono = LocalKerfTypography.current.monoMetric
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_storage),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Internal storage",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (stats.totalBytes > 0L) {
                                "${ByteFormatter.formatDecimal(stats.usedBytes)} / ${ByteFormatter.formatDecimal(stats.totalBytes)}"
                            } else {
                                "Checking storage..."
                            },
                            style = mono,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (stats.totalBytes > 0L) {
                    MetricChip(
                        text = "${ByteFormatter.formatDecimal(stats.freeBytes)} free",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { stats.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }
    }
}

@Composable
private fun ToolHubCard(
    tool: KerfTool,
    isPinnedStart: Boolean,
    onClick: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isPinnedStart) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(tool.iconRes),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                if (isPinnedStart) {
                    MetricChip(
                        text = "Start",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else if (tool.requiresShizuku) {
                    MetricChip(text = "Shizuku")
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = tool.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tool.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickLaunchStrip(
    entries: List<QuickLaunchEntry>,
    onToolClick: (KerfTool) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Pinned & recent",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            entries.forEach { entry ->
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (entry.isPinned) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (entry.isPinned) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier.clickable { onToolClick(entry.tool) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(entry.tool.iconRes),
                            contentDescription = null,
                            tint = if (entry.isPinned) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = entry.tool.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (entry.isPinned) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                        )
                        if (entry.isPinned) {
                            Icon(
                                painter = painterResource(R.drawable.ic_pin),
                                contentDescription = "Pinned",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactToolRow(
    tool: KerfTool,
    isPinnedStart: Boolean,
    onClick: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isPinnedStart) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(tool.iconRes),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = tool.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            if (isPinnedStart) {
                MetricChip(
                    text = "Start",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            } else if (tool.requiresShizuku) {
                MetricChip(text = "Shizuku")
            } else {
                Text(
                    text = tool.category.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EditToolRow(
    tool: KerfTool,
    isVisible: Boolean,
    isPinnedStart: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    canHide: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleVisibility: () -> Unit,
    onTogglePinStart: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (isVisible) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(tool.iconRes),
                contentDescription = null,
                tint = if (isVisible) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(24.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isVisible) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isPinnedStart) "Opens at launch" else tool.category.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onMoveUp,
                enabled = canMoveUp,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_up),
                    contentDescription = "Move ${tool.title} up",
                )
            }
            IconButton(
                onClick = onMoveDown,
                enabled = canMoveDown,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_down),
                    contentDescription = "Move ${tool.title} down",
                )
            }
            IconButton(onClick = onTogglePinStart) {
                Icon(
                    painter = painterResource(
                        if (isPinnedStart) R.drawable.ic_pin else R.drawable.ic_pin_outline,
                    ),
                    contentDescription = if (isPinnedStart) {
                        "Unpin ${tool.title} as start tool"
                    } else {
                        "Pin ${tool.title} as start tool"
                    },
                    tint = if (isPinnedStart) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Switch(
                checked = isVisible,
                enabled = !isVisible || canHide,
                onCheckedChange = { onToggleVisibility() },
            )
        }
    }
}
