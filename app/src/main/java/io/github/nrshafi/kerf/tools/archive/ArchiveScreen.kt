package io.github.nrshafi.kerf.tools.archive

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.KerfLoadingState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.FileShareHelper
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(
    state: ArchiveUiState,
    onBack: () -> Unit,
    onTabChange: (ArchiveTab) -> Unit,
    onPickZip: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleEntry: (String) -> Unit,
    onClearEntries: () -> Unit,
    onExtract: (Boolean) -> Unit,
    onAddSources: (List<String>) -> Unit,
    onRemoveSource: (String) -> Unit,
    onOutputNameChange: (String) -> Unit,
    onStoreOnlyChange: (Boolean) -> Unit,
    onCreateZip: () -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val semantic = LocalKerfColors.current

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onStatusMessageShown()
    }

    val openZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onPickZip(uri.toString())
    }

    val pickFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onAddSources(uris.map { it.toString() })
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_archive_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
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
                ArchiveTab.entries.forEach { tab ->
                    Tab(
                        selected = state.activeTab == tab,
                        onClick = { onTabChange(tab) },
                        text = { Text(text = tab.label) },
                    )
                }
            }

            if (state.isBusy) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    KerfLoadingState(label = "Working on archive...")
                }
            } else {
                when (state.activeTab) {
                    ArchiveTab.INSPECT_EXTRACT -> {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item {
                                Button(
                                    onClick = { openZipLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(painter = painterResource(R.drawable.ic_archive), contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(text = if (state.inspection == null) "Open ZIP archive" else "Open another ZIP")
                                }
                            }
                            if (state.errorMessage != null) {
                                item {
                                    KerfErrorCard(title = "Archive error", message = state.errorMessage)
                                }
                            }
                            state.lastExtract?.let { summary ->
                                item {
                                    OutlinedCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.medium,
                                        colors = CardDefaults.outlinedCardColors(containerColor = semantic.savingsContainer.copy(alpha = 0.4f)),
                                        border = BorderStroke(1.dp, semantic.savings.copy(alpha = 0.4f)),
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(text = "Extracted ${summary.extractedFiles.size} file(s)", style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                text = "${summary.outputDirPath} (${ByteFormatter.formatDecimal(summary.totalBytes)})",
                                                style = LocalKerfTypography.current.monoPath,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            if (summary.extractedFiles.isNotEmpty()) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val intent = FileShareHelper.buildShareIntent(
                                                            context,
                                                            summary.extractedFiles.take(20).map { File(it) },
                                                            "Share extracted files",
                                                        )
                                                        if (intent != null) context.startActivity(intent)
                                                    },
                                                ) {
                                                    Text(text = "Share extracted")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            val inspection = state.inspection
                            if (inspection == null) {
                                item {
                                    KerfEmptyState(
                                        title = "Inspect any ZIP without extracting",
                                        description = "Checks entries for Zip-Slip traversal paths before extracting selected or all files.",
                                        iconRes = R.drawable.ic_archive,
                                    )
                                }
                            } else {
                                item {
                                    OutlinedCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.medium,
                                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(text = inspection.archiveName, style = MaterialTheme.typography.titleSmall)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                MetricChip(text = "${inspection.entries.size} entries")
                                                MetricChip(text = ByteFormatter.formatDecimal(inspection.totalUncompressedBytes))
                                                if (inspection.skippedUnsafeEntries > 0) {
                                                    MetricChip(
                                                        text = "${inspection.skippedUnsafeEntries} unsafe blocked",
                                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                                        contentColor = MaterialTheme.colorScheme.error,
                                                    )
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Button(onClick = { onExtract(false) }) {
                                                    Text(text = "Extract all")
                                                }
                                                if (state.selectedEntryNames.isNotEmpty()) {
                                                    OutlinedButton(onClick = { onExtract(true) }) {
                                                        Text(text = "Extract (${state.selectedEntryNames.size})")
                                                    }
                                                    TextButton(onClick = onClearEntries) {
                                                        Text(text = "Clear")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                item {
                                    OutlinedTextField(
                                        value = state.entrySearchQuery,
                                        onValueChange = onSearchQueryChange,
                                        placeholder = { Text(text = "Filter entries...") },
                                        leadingIcon = { Icon(painter = painterResource(R.drawable.ic_search), contentDescription = null) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                items(state.visibleEntries, key = { it.name }) { entry ->
                                    val selected = entry.name in state.selectedEntryNames
                                    OutlinedCard(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !entry.isDirectory && !entry.isSuspiciousPath) {
                                                onToggleEntry(entry.name)
                                            },
                                        shape = MaterialTheme.shapes.small,
                                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                        border = BorderStroke(
                                            1.dp,
                                            if (entry.isSuspiciousPath) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
                                        ),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (!entry.isDirectory && !entry.isSuspiciousPath) {
                                                Checkbox(
                                                    checked = selected,
                                                    onCheckedChange = { onToggleEntry(entry.name) },
                                                )
                                            } else {
                                                Icon(
                                                    painter = painterResource(
                                                        if (entry.isSuspiciousPath) R.drawable.ic_warning else R.drawable.ic_folder,
                                                    ),
                                                    contentDescription = null,
                                                    tint = if (entry.isSuspiciousPath) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(12.dp).size(20.dp),
                                                )
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = entry.name,
                                                    style = LocalKerfTypography.current.monoPath,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (!entry.isDirectory) {
                                                    Text(
                                                        text = if (entry.isSuspiciousPath) {
                                                            "Blocked unsafe traversal path"
                                                        } else {
                                                            ByteFormatter.formatDecimal(entry.uncompressedBytes)
                                                        },
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = if (entry.isSuspiciousPath) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ArchiveTab.CREATE_ZIP -> {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item {
                                OutlinedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedTextField(
                                            value = state.outputArchiveName,
                                            onValueChange = onOutputNameChange,
                                            label = { Text(text = "Archive filename") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(text = "Store only (faster, no compression)", style = MaterialTheme.typography.bodyMedium)
                                            Switch(checked = state.storeOnly, onCheckedChange = onStoreOnlyChange)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = { pickFilesLauncher.launch(arrayOf("*/*")) },
                                            ) {
                                                Text(text = "Add files")
                                            }
                                            Button(
                                                onClick = onCreateZip,
                                                enabled = state.createSources.isNotEmpty(),
                                            ) {
                                                Text(text = "Create ZIP (${state.createSources.size})")
                                            }
                                        }
                                    }
                                }
                            }
                            if (state.errorMessage != null) {
                                item { KerfErrorCard(title = "Create ZIP failed", message = state.errorMessage) }
                            }
                            state.lastCreatedZipPath?.let { path ->
                                item {
                                    OutlinedCard(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.medium,
                                        colors = CardDefaults.outlinedCardColors(containerColor = semantic.savingsContainer.copy(alpha = 0.4f)),
                                        border = BorderStroke(1.dp, semantic.savings.copy(alpha = 0.4f)),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(text = "ZIP created", style = MaterialTheme.typography.titleSmall)
                                                Text(
                                                    text = "${File(path).name} · ${ByteFormatter.formatDecimal(state.lastCreatedZipBytes)}",
                                                    style = LocalKerfTypography.current.monoPath,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    val intent = FileShareHelper.buildShareIntent(context, listOf(File(path)), "Share ZIP")
                                                    if (intent != null) context.startActivity(intent)
                                                    else Toast.makeText(context, "Unable to share ZIP", Toast.LENGTH_SHORT).show()
                                                },
                                            ) {
                                                Text(text = "Share")
                                            }
                                        }
                                    }
                                }
                            }
                            items(state.createSources, key = { it.uriString }) { src ->
                                OutlinedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.small,
                                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(text = src.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (src.sizeBytes > 0L) {
                                                Text(text = ByteFormatter.formatDecimal(src.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        IconButton(onClick = { onRemoveSource(src.uriString) }) {
                                            Icon(painter = painterResource(R.drawable.ic_close), contentDescription = "Remove")
                                        }
                                    }
                                }
                            }
                            item { Spacer(modifier = Modifier.height(12.dp)) }
                        }
                    }
                }
            }
        }
    }
}
