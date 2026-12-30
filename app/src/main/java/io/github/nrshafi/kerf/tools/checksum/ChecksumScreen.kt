package io.github.nrshafi.kerf.tools.checksum

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.storage.ByteFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChecksumScreen(
    state: ChecksumUiState,
    onBack: () -> Unit,
    onPickFile: (String) -> Unit,
    onExpectedHashChange: (String) -> Unit,
    onShowMessage: (String) -> Unit,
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

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onPickFile(uri.toString())
    }

    val copyText: (String, String) -> Unit = { label, value ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        onShowMessage("Copied $label")
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_checksum_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(painter = painterResource(R.drawable.ic_checksum), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = if (state.report == null) "Pick file to inspect" else "Inspect another file")
                }
            }

            if (state.isHashing) {
                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(text = "Computing checksums...", style = MaterialTheme.typography.titleSmall)
                            LinearProgressIndicator(progress = { state.progressFraction }, modifier = Modifier.fillMaxWidth())
                            Text(
                                text = "${(state.progressFraction * 100).toInt()}%",
                                style = LocalKerfTypography.current.monoMetric,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (state.errorMessage != null) {
                item { KerfErrorCard(title = "Inspection failed", message = state.errorMessage) }
            }

            val report = state.report
            if (report == null && !state.isHashing) {
                item {
                    KerfEmptyState(
                        title = "Hashes & true magic-byte file type",
                        description = "Streams SHA-256, SHA-512, SHA-1, MD5, and CRC-32 in a single pass and flags spoofed file extensions.",
                        iconRes = R.drawable.ic_checksum,
                    )
                }
            } else if (report != null) {
                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(text = report.fileName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${ByteFormatter.formatDecimal(report.sizeBytes)} (${ByteFormatter.formatExactBytes(report.sizeBytes)})",
                                style = LocalKerfTypography.current.monoMetric,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MetricChip(text = report.magicMatch.detectedType)
                                when (report.magicMatch.extensionMatches) {
                                    true -> MetricChip(
                                        text = "Ext matches",
                                        containerColor = semantic.savingsContainer,
                                        contentColor = semantic.savings,
                                    )
                                    false -> MetricChip(
                                        text = "Ext mismatch!",
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.error,
                                    )
                                    null -> Unit
                                }
                            }
                            Text(
                                text = "MIME: ${report.magicMatch.mimeType}",
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Verify expected checksum",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            OutlinedTextField(
                                value = state.expectedHashInput,
                                onValueChange = onExpectedHashChange,
                                placeholder = { Text(text = "Paste SHA-256, SHA-512, SHA-1, MD5, or CRC-32") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            when (val v = state.verification) {
                                HashVerificationState.None -> Unit
                                is HashVerificationState.Match -> MetricChip(
                                    text = "Verified match (${v.algorithm})",
                                    containerColor = semantic.savingsContainer,
                                    contentColor = semantic.savings,
                                )
                                HashVerificationState.Mismatch -> MetricChip(
                                    text = "Mismatch — hash does not match any digest",
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                item {
                    val rows = listOf(
                        "SHA-256" to report.sha256,
                        "SHA-512" to report.sha512,
                        "SHA-1" to report.sha1,
                        "MD5" to report.md5,
                        "CRC-32" to report.crc32,
                    )
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text = "Digests", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                OutlinedButton(
                                    onClick = {
                                        val full = buildString {
                                            appendLine("File: ${report.fileName}")
                                            appendLine("Size: ${report.sizeBytes} bytes")
                                            appendLine("Type: ${report.magicMatch.detectedType} (${report.magicMatch.mimeType})")
                                            rows.forEach { (k, v) -> appendLine("$k: $v") }
                                        }
                                        copyText("Checksum report", full)
                                    },
                                ) {
                                    Text(text = "Copy all")
                                }
                            }
                            rows.forEach { (label, value) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(text = label, style = MaterialTheme.typography.labelMedium)
                                        Text(
                                            text = value,
                                            style = LocalKerfTypography.current.monoPath,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { copyText(label, value) }) {
                                        Icon(painter = painterResource(R.drawable.ic_copy), contentDescription = "Copy $label")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}
