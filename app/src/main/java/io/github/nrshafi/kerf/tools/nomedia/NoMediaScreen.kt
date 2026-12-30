package io.github.nrshafi.kerf.tools.nomedia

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.KerfLoadingState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.designsystem.PermissionBannerCard
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoMediaScreen(
    state: NoMediaUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onRescan: () -> Unit,
    onFilterChange: (NoMediaFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleFolder: (String, Boolean) -> Unit,
    onHideFolderUri: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            onHideFolderUri(uri.toString())
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val statusMessage = (state as? NoMediaUiState.Ready)?.statusMessage
    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(statusMessage)
            onStatusMessageShown()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_nomedia_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    if (state is NoMediaUiState.Ready) {
                        TextButton(onClick = { folderPicker.launch(null) }) {
                            Text("Add folder")
                        }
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
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (state) {
                is NoMediaUiState.NeedsPermission -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PermissionBannerCard(
                            title = "All files access needed",
                            description = "Grant All files access so Kerf can list media folders and toggle .nomedia markers safely.",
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

                is NoMediaUiState.Scanning -> {
                    KerfLoadingState(
                        label = "Scanning media folders",
                        detail = "${state.scannedDirs} folders checked",
                    )
                }

                is NoMediaUiState.Error -> {
                    Column(modifier = Modifier.padding(16.dp)) {
                        KerfErrorCard(
                            title = "Scan failed",
                            message = state.message,
                            onRetry = onRescan,
                        )
                    }
                }

                is NoMediaUiState.Ready -> {
                    val visible = state.visibleEntries
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item {
                            OutlinedTextField(
                                value = state.searchQuery,
                                onValueChange = onSearchQueryChange,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("Filter folders") },
                                leadingIcon = {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_search),
                                        contentDescription = null,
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
                            )
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                NoMediaFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = state.filter == filter,
                                        onClick = { onFilterChange(filter) },
                                        label = { Text(filter.label) },
                                    )
                                }
                            }
                        }

                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MetricChip(text = "${state.entries.size} folders")
                                MetricChip(
                                    text = "${state.hiddenCount} hidden",
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }

                        if (visible.isEmpty()) {
                            item {
                                KerfEmptyState(
                                    title = "No matching folders",
                                    description = "Use Add folder to create a .nomedia marker inside any subfolder.",
                                    iconRes = R.drawable.ic_nomedia,
                                    actionLabel = "Add folder",
                                    onAction = { folderPicker.launch(null) },
                                )
                            }
                        } else {
                            items(visible, key = { it.folderPath }) { entry ->
                                OutlinedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.outlinedCardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.displayPath,
                                                style = LocalKerfTypography.current.monoPath,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                MetricChip(
                                                    text = if (entry.hasNoMedia) "Hidden" else "Visible",
                                                    containerColor = if (entry.hasNoMedia) {
                                                        MaterialTheme.colorScheme.secondaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                                    },
                                                    contentColor = if (entry.hasNoMedia) {
                                                        MaterialTheme.colorScheme.onSecondaryContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                )
                                                MetricChip(text = "${entry.mediaFileCount} media")
                                                if (entry.isProtectedSystemOrKerf) {
                                                    MetricChip(text = "Protected")
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Switch(
                                            checked = entry.hasNoMedia,
                                            enabled = !entry.isProtectedSystemOrKerf,
                                            onCheckedChange = { checked ->
                                                onToggleFolder(entry.folderPath, checked)
                                            },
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
}
