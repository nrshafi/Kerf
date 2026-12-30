package io.github.nrshafi.kerf.tools.vault

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedSecureTextField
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import java.io.File

private const val MIN_PASSPHRASE_LENGTH = 6

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    state: VaultUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onTabChange: (VaultTab) -> Unit,
    onSourcePicked: (String) -> Unit,
    onMoveOriginalChange: (Boolean) -> Unit,
    onLockToVaultFolder: (CharArray) -> Unit,
    onLockToSafUri: (String, CharArray) -> Unit,
    onUnlockToFolder: (String, CharArray) -> Unit,
    onUnlockToSafUri: (String, String, CharArray) -> Unit,
    onRequestTrashEntry: (VaultEntryItem) -> Unit,
    onDismissTrashDialog: () -> Unit,
    onConfirmTrashEntry: () -> Unit,
    onRefreshEntries: () -> Unit,
    onShowMessage: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    val lockPassState = rememberTextFieldState()
    val lockConfirmState = rememberTextFieldState()
    var showLockPass by rememberSaveable { mutableStateOf(false) }

    var pendingUnlockTarget by remember { mutableStateOf<String?>(null) }
    var pendingUnlockLabel by remember { mutableStateOf("") }
    val unlockPassState = rememberTextFieldState()
    var showUnlockPass by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onStatusMessageShown()
    }

    LaunchedEffect(state.lastResult) {
        if (state.lastResult is VaultCryptoResult.Locked) {
            lockPassState.clearText()
            lockConfirmState.clearText()
        }
    }

    val pickSourceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { onSourcePicked(it.toString()) }
    }

    val createVaultSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { destUri ->
        val p1 = lockPassState.text.toString()
        val p2 = lockConfirmState.text.toString()
        if (destUri != null && p1.length >= MIN_PASSPHRASE_LENGTH && p1 == p2) {
            val chars = p1.toCharArray()
            onLockToSafUri(destUri.toString(), chars)
        }
    }

    val pickVaultFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            pendingUnlockTarget = uri.toString()
            pendingUnlockLabel = uri.lastPathSegment?.substringAfterLast('/') ?: "vault file"
            unlockPassState.clearText()
        }
    }

    val createUnlockedSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { destUri ->
        val src = pendingUnlockTarget
        val p = unlockPassState.text.toString()
        if (destUri != null && src != null && p.isNotEmpty()) {
            val chars = p.toCharArray()
            onUnlockToSafUri(src, destUri.toString(), chars)
            pendingUnlockTarget = null
            unlockPassState.clearText()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_vault_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    if (state.activeTab == VaultTab.UNLOCK && state.hasAllFilesAccess) {
                        IconButton(onClick = onRefreshEntries, enabled = !state.isBusy) {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = "Refresh vault",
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VaultTab.entries.forEach { tab ->
                        FilterChip(
                            selected = state.activeTab == tab,
                            onClick = { onTabChange(tab) },
                            label = { Text(text = tab.label) },
                            enabled = !state.isBusy,
                        )
                    }
                }
            }

            if (state.isBusy) {
                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = state.busyMessage ?: "Working...",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            state.lastResult?.let { result ->
                item {
                    VaultResultCard(
                        result = result,
                        onShareLocked = { pathOrUri -> shareVaultFile(context, pathOrUri, onShowMessage) },
                    )
                }
            }

            if (state.activeTab == VaultTab.LOCK) {
                item {
                    LockFileCard(
                        state = state,
                        passphraseState = lockPassState,
                        confirmPassphraseState = lockConfirmState,
                        showPassphrase = showLockPass,
                        onToggleShowPassphrase = { showLockPass = !showLockPass },
                        onPickFile = { pickSourceLauncher.launch(arrayOf("*/*")) },
                        onMoveOriginalChange = onMoveOriginalChange,
                        onLockClick = {
                            val src = state.selectedSource ?: return@LockFileCard
                            if (state.hasAllFilesAccess) {
                                onLockToVaultFolder(lockPassState.text.toString().toCharArray())
                            } else {
                                createVaultSafLauncher.launch(VaultCryptoEngine.buildVaultFileName(src.displayName))
                            }
                        },
                    )
                }
            } else {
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
                                text = "Portable .kerfvault files",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (state.hasAllFilesAccess) {
                                    "Stored in Documents/KerfVault (hidden with .nomedia). Unlocked files save safely to Documents/KerfUnlocked without overwriting."
                                } else {
                                    "Pick any .kerfvault file anywhere on your phone or SD card to decrypt offline without granting All files access."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = { pickVaultFileLauncher.launch(arrayOf("*/*")) },
                                enabled = !state.isBusy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(text = "Unlock any .kerfvault file...")
                            }
                        }
                    }
                }

                if (state.hasAllFilesAccess && state.vaultEntries.isEmpty() && !state.isBusy) {
                    item {
                        KerfEmptyState(
                            title = "Vault folder is empty",
                            description = "Locked files saved in Documents/KerfVault appear here. Each file is encrypted with AES-256-GCM and a random salt/IV.",
                            iconRes = R.drawable.ic_lock,
                            actionLabel = "Lock a file",
                            onAction = { onTabChange(VaultTab.LOCK) },
                        )
                    }
                } else {
                    items(items = state.vaultEntries, key = { it.path }) { entry ->
                        VaultEntryRow(
                            entry = entry,
                            enabled = !state.isBusy,
                            onUnlock = {
                                pendingUnlockTarget = entry.path
                                pendingUnlockLabel = entry.fileName
                                unlockPassState.clearText()
                            },
                            onShare = { shareVaultFile(context, entry.path, onShowMessage) },
                            onTrash = { onRequestTrashEntry(entry) },
                        )
                    }
                }
            }
        }
    }

    if (pendingUnlockTarget != null) {
        val target = pendingUnlockTarget.orEmpty()
        AlertDialog(
            onDismissRequest = {
                pendingUnlockTarget = null
                unlockPassState.clearText()
            },
            title = { Text(text = "Unlock file") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = pendingUnlockLabel,
                        style = LocalKerfTypography.current.monoPath,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    OutlinedSecureTextField(
                        state = unlockPassState,
                        label = { Text(text = "Passphrase") },
                        textObfuscationMode = if (showUnlockPass) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                        trailingIcon = {
                            TextButton(onClick = { showUnlockPass = !showUnlockPass }) {
                                Text(text = if (showUnlockPass) "Hide" else "Show")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = unlockPassState.text.isNotEmpty() && !state.isBusy,
                    onClick = {
                        if (state.hasAllFilesAccess) {
                            val chars = unlockPassState.text.toString().toCharArray()
                            onUnlockToFolder(target, chars)
                            pendingUnlockTarget = null
                            unlockPassState.clearText()
                        } else {
                            val suggested = pendingUnlockLabel.removeSuffix(VaultCryptoEngine.VAULT_EXTENSION)
                                .ifBlank { "unlocked_file" }
                            createUnlockedSafLauncher.launch(suggested)
                        }
                    },
                ) {
                    Text(text = if (state.hasAllFilesAccess) "Unlock" else "Save unlocked...")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingUnlockTarget = null
                        unlockPassState.clearText()
                    },
                ) {
                    Text(text = "Cancel")
                }
            },
        )
    }

    state.pendingTrashEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = onDismissTrashDialog,
            title = { Text(text = "Move vault file to Trash?") },
            text = {
                Text(
                    text = "${entry.fileName} (${ByteFormatter.formatDecimal(entry.sizeBytes)}) will be moved to Trash where you can restore it for 30 days.",
                )
            },
            confirmButton = {
                Button(onClick = onConfirmTrashEntry) {
                    Text(text = "Move to Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissTrashDialog) {
                    Text(text = "Cancel")
                }
            },
        )
    }
}

@Composable
private fun LockFileCard(
    state: VaultUiState,
    passphraseState: TextFieldState,
    confirmPassphraseState: TextFieldState,
    showPassphrase: Boolean,
    onToggleShowPassphrase: () -> Unit,
    onPickFile: () -> Unit,
    onMoveOriginalChange: (Boolean) -> Unit,
    onLockClick: () -> Unit,
) {
    val src = state.selectedSource
    val passphrase = passphraseState.text.toString()
    val confirmPassphrase = confirmPassphraseState.text.toString()
    val canTrashOriginal = src != null &&
        state.hasAllFilesAccess &&
        !src.writableLocalPath.isNullOrBlank() &&
        !src.isProtectedByExclusion
    val passphraseReady = passphrase.length >= MIN_PASSPHRASE_LENGTH && passphrase == confirmPassphrase
    val passMismatch = confirmPassphrase.isNotEmpty() && passphrase != confirmPassphrase
    val passTooShort = passphrase.isNotEmpty() && passphrase.length < MIN_PASSPHRASE_LENGTH

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Encrypt with AES-256-GCM",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Uses Android's built-in AES-256-GCM and PBKDF2-HMAC-SHA256 (210,000 iterations) with a random salt and chunked authentication. Passphrases are never stored — if lost, files cannot be recovered.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onPickFile,
                enabled = !state.isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (src == null) "Choose file to lock" else "Replace: ${src.displayName}")
            }
            if (src != null) {
                MetricChip(
                    text = "${src.displayName} · ${ByteFormatter.formatDecimal(src.sizeBytes)}",
                )
            }
            OutlinedSecureTextField(
                state = passphraseState,
                label = { Text(text = "Passphrase (min $MIN_PASSPHRASE_LENGTH chars)") },
                isError = passTooShort,
                textObfuscationMode = if (showPassphrase) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                ),
                trailingIcon = {
                    TextButton(onClick = onToggleShowPassphrase) {
                        Text(text = if (showPassphrase) "Hide" else "Show")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedSecureTextField(
                state = confirmPassphraseState,
                label = { Text(text = "Confirm passphrase") },
                isError = passMismatch,
                supportingText = if (passMismatch) {
                    { Text(text = "Passphrases do not match") }
                } else {
                    null
                },
                textObfuscationMode = if (showPassphrase) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Move original to Trash",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when {
                            src == null -> "Optional after verifying the encrypted .kerfvault file."
                            src.isProtectedByExclusion -> "Disabled: file is inside an Excluded folder."
                            !state.hasAllFilesAccess -> "All files access required to Trash originals; keeps copy safely."
                            src.writableLocalPath.isNullOrBlank() -> "Read-only document URI; original stays untouched."
                            else -> "Only runs after the encrypted output passes verification."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = state.moveOriginalToTrash && canTrashOriginal,
                    enabled = canTrashOriginal && !state.isBusy,
                    onCheckedChange = onMoveOriginalChange,
                )
            }
            Button(
                onClick = onLockClick,
                enabled = src != null && passphraseReady && !state.isBusy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_lock),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = if (state.hasAllFilesAccess) "Lock to Documents/KerfVault" else "Lock & choose save location")
            }
        }
    }
}

@Composable
private fun VaultResultCard(
    result: VaultCryptoResult,
    onShareLocked: (String) -> Unit,
) {
    val semantic = LocalKerfColors.current
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (result) {
                is VaultCryptoResult.Locked -> {
                    MetricChip(
                        text = "Encrypted · ${ByteFormatter.formatDecimal(result.encryptedBytes)}",
                        containerColor = semantic.savingsContainer,
                        contentColor = semantic.savings,
                    )
                    Text(
                        text = result.vaultFileName,
                        style = LocalKerfTypography.current.monoPath,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (result.originalMovedToTrash) {
                        Text(
                            text = "Original moved to Trash.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (!result.trashNote.isNullOrBlank()) {
                        Text(
                            text = result.trashNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(onClick = { onShareLocked(result.outputPathOrUri) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Share .kerfvault")
                    }
                }
                is VaultCryptoResult.Unlocked -> {
                    MetricChip(
                        text = "Unlocked · ${ByteFormatter.formatDecimal(result.restoredBytes)}",
                        containerColor = semantic.savingsContainer,
                        contentColor = semantic.savings,
                    )
                    Text(
                        text = "Restored ${result.originalName}",
                        style = LocalKerfTypography.current.monoPath,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                is VaultCryptoResult.Error -> {
                    Text(
                        text = result.reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultEntryRow(
    entry: VaultEntryItem,
    enabled: Boolean,
    onUnlock: () -> Unit,
    onShare: () -> Unit,
    onTrash: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_lock),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.fileName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = ByteFormatter.formatDecimal(entry.sizeBytes),
                        style = LocalKerfTypography.current.monoMetric,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onUnlock, enabled = enabled) {
                    Text(text = "Unlock")
                }
                TextButton(onClick = onShare, enabled = enabled) {
                    Text(text = "Share")
                }
                TextButton(onClick = onTrash, enabled = enabled) {
                    Text(text = "Trash")
                }
            }
        }
    }
}

private fun shareVaultFile(context: Context, pathOrUri: String, onError: (String) -> Unit) {
    val uri = if (pathOrUri.startsWith("content://")) {
        pathOrUri.toUri()
    } else {
        try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(pathOrUri))
        } catch (_: IllegalArgumentException) {
            onError("Vault file cannot be shared from this path")
            return
        }
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/octet-stream"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("Kerf vault file", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(
            Intent.createChooser(intent, "Share vault file").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
    } catch (_: ActivityNotFoundException) {
        onError("No app available to share vault file")
    }
}
