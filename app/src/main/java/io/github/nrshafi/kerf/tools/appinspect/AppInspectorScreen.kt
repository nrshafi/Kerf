package io.github.nrshafi.kerf.tools.appinspect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import io.github.nrshafi.kerf.core.designsystem.KerfLoadingState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.storage.ByteFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppInspectorScreen(
    state: AppInspectorUiState,
    onBack: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleSystemApps: () -> Unit,
    onOpenPackage: (String) -> Unit,
    onCloseDetail: () -> Unit,
    onTabChange: (AppInspectTab) -> Unit,
    onToggleExportedOnly: () -> Unit,
    onShowMessage: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        if (!state.statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(state.statusMessage)
            onStatusMessageShown()
        }
    }

    val detail = state.selectedDetail
    BackHandler(enabled = detail != null) {
        onCloseDetail()
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = detail?.summary?.label ?: stringResource(R.string.tool_app_inspect_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = if (detail != null) onCloseDetail else onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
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
            when {
                state.isLoadingDetail -> {
                    KerfLoadingState(label = "Inspecting package manifest")
                }

                detail != null -> {
                    DetailView(
                        detail = detail,
                        activeTab = state.activeTab,
                        exportedOnly = state.exportedOnly,
                        onTabChange = onTabChange,
                        onToggleExportedOnly = onToggleExportedOnly,
                        onCopyText = { label, value ->
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
                            onShowMessage("$label copied")
                        },
                        onShareReport = { report ->
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            context.startActivity(Intent.createChooser(send, "Share inspection report"))
                        },
                    )
                }

                state.isLoadingList -> {
                    KerfLoadingState(label = "Reading installed packages locally")
                }

                else -> {
                    val visible = state.visibleApps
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
                                label = { Text("Search apps or package name") },
                                leadingIcon = {
                                    Icon(painterResource(R.drawable.ic_search), contentDescription = null)
                                },
                                trailingIcon = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { onSearchQueryChange("") }) {
                                            Icon(painterResource(R.drawable.ic_close), contentDescription = "Clear")
                                        }
                                    }
                                },
                            )
                        }
                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FilterChip(
                                    selected = state.includeSystemApps,
                                    onClick = onToggleSystemApps,
                                    label = { Text("Show system apps") },
                                )
                                MetricChip(text = "${visible.size} apps")
                            }
                        }

                        if (visible.isEmpty()) {
                            item {
                                KerfEmptyState(
                                    title = "No matching apps",
                                    description = "Try clearing your search or enabling Show system apps.",
                                    iconRes = R.drawable.ic_app_inspect,
                                )
                            }
                        } else {
                            items(visible, key = { it.packageName }) { app ->
                                OutlinedCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenPackage(app.packageName) },
                                    shape = MaterialTheme.shapes.medium,
                                    colors = CardDefaults.outlinedCardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = LocalKerfTypography.current.monoPath,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            MetricChip(text = "v${app.versionName}")
                                            MetricChip(text = "API ${app.targetSdk}")
                                            MetricChip(text = ByteFormatter.formatDecimal(app.apkSizeBytes))
                                            if (app.isDebuggable) {
                                                MetricChip(
                                                    text = "Debuggable",
                                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                                )
                                            }
                                            if (app.isSystemApp) {
                                                MetricChip(text = "System")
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
    }
}

@Composable
private fun DetailView(
    detail: AppInspectDetail,
    activeTab: AppInspectTab,
    exportedOnly: Boolean,
    onTabChange: (AppInspectTab) -> Unit,
    onToggleExportedOnly: () -> Unit,
    onCopyText: (label: String, value: String) -> Unit,
    onShareReport: (String) -> Unit,
) {
    val s = detail.summary
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppInspectTab.entries.forEach { tab ->
                    FilterChip(
                        selected = activeTab == tab,
                        onClick = { onTabChange(tab) },
                        label = { Text(tab.label) },
                    )
                }
            }
        }

        when (activeTab) {
            AppInspectTab.OVERVIEW -> {
                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = s.packageName,
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MetricChip(text = "v${s.versionName} (${s.versionCode})")
                                MetricChip(text = "min ${s.minSdk} / target ${s.targetSdk}")
                                MetricChip(text = ByteFormatter.formatDecimal(s.apkSizeBytes))
                            }
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                MetricChip(text = "allowBackup=${s.allowBackup}")
                                MetricChip(text = "splits=${s.splitCount}")
                                if (s.isDebuggable) {
                                    MetricChip(
                                        text = "Debuggable",
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Permissions: ${detail.permissions.size} total · ${detail.dangerousCount} dangerous (${detail.grantedDangerousCount} granted)",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = "Components: ${detail.components.size} total · ${detail.unguardedExportedCount} unguarded exported",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }

                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = if (detail.hasMultipleSigners) "Signing certificates (multi-signer)" else "Signing certificate SHA-256",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            if (detail.signingCertSha256List.isEmpty()) {
                                Text("No certificate info available", style = MaterialTheme.typography.bodySmall)
                            } else {
                                detail.signingCertSha256List.forEach { cert ->
                                    Text(
                                        text = cert,
                                        style = LocalKerfTypography.current.monoPath,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedButton(onClick = { onCopyText("Cert SHA-256", cert) }) {
                                        Text("Copy SHA-256")
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                onCopyText("App report", AppInspectorLogic.buildTextReport(detail))
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Copy report")
                        }
                        OutlinedButton(
                            onClick = { onShareReport(AppInspectorLogic.buildTextReport(detail)) },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Share report")
                        }
                    }
                }
            }

            AppInspectTab.PERMISSIONS -> {
                if (detail.permissions.isEmpty()) {
                    item {
                        KerfEmptyState(
                            title = "No requested permissions",
                            description = "This package does not declare any permissions in its manifest.",
                            iconRes = R.drawable.ic_shield,
                        )
                    }
                } else {
                    items(detail.permissions, key = { it.name }) { perm ->
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(text = perm.shortName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = perm.name,
                                    style = LocalKerfTypography.current.monoPath,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (perm.isDangerous) {
                                        MetricChip(
                                            text = "Dangerous",
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                    }
                                    MetricChip(
                                        text = if (perm.isGranted) "Granted" else "Denied",
                                        containerColor = if (perm.isGranted) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                        contentColor = if (perm.isGranted) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AppInspectTab.COMPONENTS -> {
                item {
                    FilterChip(
                        selected = exportedOnly,
                        onClick = onToggleExportedOnly,
                        label = { Text("Exported only") },
                    )
                }
                val filtered = if (exportedOnly) detail.components.filter { it.exported } else detail.components
                if (filtered.isEmpty()) {
                    item {
                        KerfEmptyState(
                            title = "No components match",
                            description = if (exportedOnly) "Disable Exported only to inspect private components." else "No declared components found.",
                            iconRes = R.drawable.ic_app_inspect,
                        )
                    }
                } else {
                    items(filtered, key = { "${it.kind}:${it.name}" }) { comp ->
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MetricChip(text = comp.kind)
                                    if (comp.exported) {
                                        MetricChip(
                                            text = if (comp.isUnguardedExported) "Exported · Unguarded" else "Exported",
                                            containerColor = if (comp.isUnguardedExported) {
                                                MaterialTheme.colorScheme.errorContainer
                                            } else {
                                                MaterialTheme.colorScheme.tertiaryContainer
                                            },
                                            contentColor = if (comp.isUnguardedExported) {
                                                MaterialTheme.colorScheme.onErrorContainer
                                            } else {
                                                MaterialTheme.colorScheme.onTertiaryContainer
                                            },
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = comp.name,
                                    style = LocalKerfTypography.current.monoPath,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (!comp.requiredPermission.isNullOrBlank()) {
                                    Text(
                                        text = "Requires: ${comp.requiredPermission}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
