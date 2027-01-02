package io.github.nrshafi.kerf.shell.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nrshafi.kerf.BuildConfig
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.designsystem.ThemeMode
import io.github.nrshafi.kerf.core.storage.BackupRestoreMode
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onBack: () -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onOledBlackChange: (Boolean) -> Unit,
    onAddExcludedFolder: (String) -> String?,
    onRemoveExcludedFolder: (String) -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onClearCrashLogs: () -> Unit,
    onOpenCacheCleaner: () -> Unit,
    onOpenAutoClicker: () -> Unit,
    onExportBackup: (String) -> Unit = {},
    onPreviewBackup: (String) -> Unit = {},
    onDismissBackupPreview: () -> Unit = {},
    onApplyBackup: (BackupRestoreMode) -> Unit = {},
    onBackupStatusShown: () -> Unit = {},
    onRunSelfTest: () -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showAddExclusionDialog by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshDiagnostics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.backupStatusMessage) {
        val msg = state.backupStatusMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        onBackupStatusShown()
    }

    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        uri?.let { onExportBackup(it.toString()) }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { onPreviewBackup(it.toString()) }
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        onRefreshDiagnostics()
    }

    val excludeTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            val err = onAddExcludedFolder(treeUri.toString())
            if (err != null) {
                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(text = "Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SettingsSectionCard(title = "Appearance") {
                    Text(
                        text = "Theme mode",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val options = listOf(
                        ThemeMode.SYSTEM to "System",
                        ThemeMode.LIGHT to "Light",
                        ThemeMode.DARK to "Dark",
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        options.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = state.themeMode == mode,
                                onClick = { onThemeModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = options.size,
                                ),
                            ) {
                                Text(text = label)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsToggleRow(
                        title = "Dynamic color",
                        subtitle = if (state.dynamicColorSupported) {
                            "Follow wallpaper colors on Android 12+"
                        } else {
                            "Requires Android 12 or newer; using Kerf palette"
                        },
                        checked = state.dynamicColorEnabled && state.dynamicColorSupported,
                        enabled = state.dynamicColorSupported,
                        onCheckedChange = onDynamicColorChange,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    SettingsToggleRow(
                        title = "OLED pure black",
                        subtitle = "Use true #000000 surfaces in dark theme",
                        checked = state.oledBlackEnabled,
                        enabled = state.themeMode != ThemeMode.LIGHT,
                        onCheckedChange = onOledBlackChange,
                    )
                }
            }

            item {
                SettingsSectionCard(title = "Excluded folders") {
                    Text(
                        text = "Excluded folders are never sorted or deleted by any Kerf tool (including Trash, Auto-sorter, Duplicates, WhatsApp cleanup, Swipe review, and Leftovers).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (state.excludedFolders.isEmpty()) {
                        Text(
                            text = "No folders excluded yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        state.excludedFolders.forEachIndexed { index, path ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = path,
                                    style = LocalKerfTypography.current.monoPath,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { onRemoveExcludedFolder(path) }) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = "Remove exclusion",
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(onClick = { showAddExclusionDialog = true }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Add excluded folder")
                    }
                }
            }

            item {
                val semantic = LocalKerfColors.current
                SettingsSectionCard(title = "Backup & restore") {
                    Text(
                        text = "Export preferences, Hub order/pins, excluded folders, Auto-sorter rules, Counters, and Auto Clicker profiles to one local kerf_backup_v1.json file.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Excluded for safety: encrypted .kerfvault files/passphrases, .KerfTrash binaries, and crash logs.",
                        style = MaterialTheme.typography.bodySmall,
                        color = semantic.savings,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { backupExportLauncher.launch("kerf_backup_v1.json") },
                            enabled = !state.backupBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = if (state.backupBusy) "Working..." else "Export JSON")
                        }
                        OutlinedButton(
                            onClick = { backupImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                            enabled = !state.backupBusy,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "Restore...")
                        }
                    }
                }
            }

            state.pendingBackupPreview?.let { preview ->
                item {
                    AlertDialog(
                        onDismissRequest = onDismissBackupPreview,
                        title = { Text(text = "Restore backup (schema v${preview.payload.schemaVersion})") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "From Kerf ${preview.payload.appVersionName.ifBlank { "unknown" }}:",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(text = "• ${preview.counterCount} counter(s)")
                                Text(text = "• ${preview.clickProfileCount} Auto Clicker profile(s)")
                                Text(text = "• ${preview.sorterRuleCount} Auto-sorter rule(s)")
                                Text(text = "• ${preview.excludedFolderCount} excluded folder(s)")
                                Text(text = "• Preferences: ${if (preview.hasPreferences) "included" else "default"}")
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Merge keeps existing items with different IDs. Replace overwrites each section cleanly.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        confirmButton = {
                            Button(onClick = { onApplyBackup(BackupRestoreMode.MERGE) }) {
                                Text(text = "Merge")
                            }
                        },
                        dismissButton = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(onClick = onDismissBackupPreview) {
                                    Text(text = "Cancel")
                                }
                                OutlinedButton(onClick = { onApplyBackup(BackupRestoreMode.REPLACE) }) {
                                    Text(text = "Replace")
                                }
                            }
                        },
                    )
                }
            }

            item {
                val semantic = LocalKerfColors.current
                SettingsSectionCard(title = "Permissions & access") {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (state.permissions.offlineVerified) {
                            semantic.savingsContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (state.permissions.offlineVerified) R.drawable.ic_shield else R.drawable.ic_warning,
                                ),
                                contentDescription = null,
                                tint = if (state.permissions.offlineVerified) {
                                    semantic.savings
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (state.permissions.offlineVerified) {
                                    "Offline verified: 0 network permissions"
                                } else {
                                    "Audit warning: ${state.permissions.forbiddenPermissionsFound.joinToString()}"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = if (state.permissions.offlineVerified) {
                                    semantic.savings
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    PermissionStatusRow(
                        title = "All files access",
                        subtitle = "MANAGE_EXTERNAL_STORAGE · Used by Storage treemap, Auto-sorter, Duplicate finder, WhatsApp cleanup, Trash, Empty sweeper, APK manager, Batch renamer, Age radar, .nomedia, Folder diff, Near-dupes, and Swipe photos.",
                        granted = state.permissions.allFilesAccess,
                        statusLabel = if (state.permissions.allFilesAccess) "Granted" else "Optional",
                        actionLabel = if (state.permissions.allFilesAccess) "Manage" else "Grant",
                        onAction = {
                            try {
                                context.startActivity(StoragePermissionHelper.buildAllFilesAccessIntent(context))
                            } catch (_: Exception) {
                                Toast.makeText(context, "Unable to open system storage settings", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    PermissionStatusRow(
                        title = "Media read access",
                        subtitle = "READ_MEDIA_* · Fallback for Media & EXIF, Swipe review, Near-dupes, Image stitcher, and Frame grabber when All files access is off.",
                        granted = state.permissions.mediaReadAccess,
                        statusLabel = if (state.permissions.mediaReadAccess) "Granted" else "Optional",
                        actionLabel = if (state.permissions.mediaReadAccess) null else "Allow",
                        onAction = {
                            mediaPermissionLauncher.launch(StoragePermissionHelper.requiredMediaPermissions())
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    PermissionStatusRow(
                        title = "Shizuku / Sui bridge",
                        subtitle = "${state.permissions.shizukuStatusLabel} · Optional shell bridge for Cache & leftover cleaner and Auto clicker (zero AccessibilityService or overlay permissions).",
                        granted = state.permissions.shizukuStatusLabel.startsWith("Ready"),
                        statusLabel = if (state.permissions.shizukuStatusLabel.startsWith("Ready")) "Ready" else "Optional",
                        actionLabel = "Open tool",
                        onAction = onOpenCacheCleaner,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    PermissionStatusRow(
                        title = "Installed app metadata",
                        subtitle = "QUERY_ALL_PACKAGES · Local only for Cache cleaner, APK manager, App inspector, and Auto clicker target-app picker.",
                        granted = true,
                        statusLabel = "Local only",
                        actionLabel = null,
                        onAction = {},
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    PermissionStatusRow(
                        title = "Auto Clicker (Shizuku only)",
                        subtitle = "Uses Shizuku shell input injection for taps, holds, swipes, and key actions. Zero BIND_ACCESSIBILITY_SERVICE and zero SYSTEM_ALERT_WINDOW permissions.",
                        granted = true,
                        statusLabel = "Shizuku only",
                        actionLabel = "Open tool",
                        onAction = onOpenAutoClicker,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    PermissionStatusRow(
                        title = "Haptics & rear torch",
                        subtitle = "VIBRATE provides tactile ticks for Counter and Morse signaling. Rear LED torch uses CameraManager torch mode with zero CAMERA or WRITE_SETTINGS permissions.",
                        granted = true,
                        statusLabel = "Local only",
                        actionLabel = null,
                        onAction = {},
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            try {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                Toast.makeText(context, "Unable to open app settings", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = "Open Android app permissions")
                    }
                }
            }

            if (showAddExclusionDialog) {
                item {
                    AddExcludedFolderDialog(
                        onDismiss = { showAddExclusionDialog = false },
                        onPickTree = {
                            showAddExclusionDialog = false
                            excludeTreeLauncher.launch(null)
                        },
                        onAddPath = { raw ->
                            val err = onAddExcludedFolder(raw)
                            if (err == null) {
                                showAddExclusionDialog = false
                            } else {
                                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                }
            }

            item {
                val semantic = LocalKerfColors.current
                SettingsSectionCard(title = "Diagnostics") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onRunSelfTest,
                            enabled = !state.isRunningSelfTest,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = if (state.isRunningSelfTest) "Running..." else "Run hardware self-test")
                        }
                        if (state.selfTestReport != null) {
                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Kerf QA report", state.selfTestReport))
                                    Toast.makeText(context, "QA report copied", Toast.LENGTH_SHORT).show()
                                },
                            ) {
                                Text(text = "Copy QA report")
                            }
                        }
                    }
                    if (state.selfTestChecks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        state.selfTestChecks.forEach { check ->
                            val chipBg = when (check.status) {
                                SelfTestStatus.PASS -> semantic.savingsContainer
                                SelfTestStatus.WARN -> MaterialTheme.colorScheme.errorContainer
                                SelfTestStatus.INFO -> MaterialTheme.colorScheme.surfaceContainerHigh
                            }
                            val chipFg = when (check.status) {
                                SelfTestStatus.PASS -> semantic.savings
                                SelfTestStatus.WARN -> MaterialTheme.colorScheme.error
                                SelfTestStatus.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MetricChip(
                                    text = check.status.label,
                                    containerColor = chipBg,
                                    contentColor = chipFg,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = check.title,
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = check.detail,
                                        style = LocalKerfTypography.current.monoPath,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Local crash logs (${state.recentCrashLogs.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row {
                            if (state.recentCrashLogs.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        val combined = state.recentCrashLogs.joinToString("\n\n---\n\n") { it.content }
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("Kerf crash logs", combined))
                                        Toast.makeText(context, "Crash logs copied", Toast.LENGTH_SHORT).show()
                                    },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_copy),
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Copy log")
                                }
                                TextButton(onClick = onClearCrashLogs) {
                                    Text(text = "Clear logs")
                                }
                            }
                        }
                    }
                    if (state.recentCrashLogs.isEmpty()) {
                        Text(
                            text = "No uncaught crashes recorded on this device. Logs stay strictly local inside app storage.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val formatter = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
                        Spacer(modifier = Modifier.height(8.dp))
                        state.recentCrashLogs.forEach { entry ->
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = formatter.format(Date(entry.timestampMillis)),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = entry.content.lineSequence().take(6).joinToString("\n"),
                                        style = LocalKerfTypography.current.monoPath,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 6,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SettingsSectionCard(title = "About") {
                    Text(
                        text = "Kerf ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = BuildConfig.APPLICATION_ID,
                        style = LocalKerfTypography.current.monoPath,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "100% offline Android utility licensed under Apache License 2.0. Zero internet permission, zero ads, and zero proprietary tracking SDKs.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Output folders: Pictures/Kerf, Movies/Kerf, Music/Kerf",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "UX and architecture patterns informed by open-source projects including ImageToolbox, Essentials, EXIF Eraser, Unitto, SD Maid SE, Seal, and MaterialFiles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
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
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    statusLabel: String,
    actionLabel: String?,
    onAction: () -> Unit,
) {
    val semantic = LocalKerfColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.width(8.dp))
                MetricChip(
                    text = statusLabel,
                    containerColor = if (granted) semantic.savingsContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (granted) semantic.savings else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (actionLabel != null) {
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onAction) {
                Text(text = actionLabel)
            }
        }
    }
}

@Composable
private fun AddExcludedFolderDialog(
    onDismiss: () -> Unit,
    onPickTree: () -> Unit,
    onAddPath: (String) -> Unit,
) {
    var rawPath by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Add excluded folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Files inside this folder and its subfolders will never be sorted or deleted by any Kerf tool.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onPickTree,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Pick folder")
                }
                OutlinedTextField(
                    value = rawPath,
                    onValueChange = { rawPath = it },
                    label = { Text(text = "Relative path") },
                    placeholder = { Text(text = "e.g. Documents/Private") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAddPath(rawPath) },
                enabled = rawPath.isNotBlank(),
            ) {
                Text(text = "Exclude")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}
