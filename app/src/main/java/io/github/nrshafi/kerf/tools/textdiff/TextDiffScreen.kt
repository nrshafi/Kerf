package io.github.nrshafi.kerf.tools.textdiff

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.MetricChip

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextDiffScreen(
    state: TextDiffUiState,
    onBack: () -> Unit,
    onOriginalChange: (String) -> Unit,
    onModifiedChange: (String) -> Unit,
    onLoadOriginal: (Uri) -> Unit,
    onLoadModified: (Uri) -> Unit,
    onSwap: () -> Unit,
    onToggleIgnoreCase: () -> Unit,
    onToggleIgnoreWhitespace: () -> Unit,
    onToggleChangesOnly: () -> Unit,
    onClear: () -> Unit,
    onShowMessage: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val leftPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onLoadOriginal(uri)
    }
    val rightPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onLoadModified(uri)
    }

    LaunchedEffect(state.statusMessage) {
        if (!state.statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(state.statusMessage)
            onStatusMessageShown()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_text_diff_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = onSwap) { Text("Swap") }
                    TextButton(onClick = onClear) { Text("Clear") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        val result = state.result
        val displayedLines = remember(result, state.changesOnly) {
            val all = result?.lines.orEmpty()
            if (state.changesOnly) all.filter { it.kind != TextDiffLineKind.EQUAL } else all
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Original", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = { leftPicker.launch(arrayOf("text/*", "application/octet-stream")) }) {
                            Text("Load file")
                        }
                    }
                    OutlinedTextField(
                        value = state.originalText,
                        onValueChange = onOriginalChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp, max = 180.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        placeholder = { Text("Paste original text or load a file") },
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Modified", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = { rightPicker.launch(arrayOf("text/*", "application/octet-stream")) }) {
                            Text("Load file")
                        }
                    }
                    OutlinedTextField(
                        value = state.modifiedText,
                        onValueChange = onModifiedChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp, max = 180.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        placeholder = { Text("Paste modified text or load a file") },
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.ignoreCase,
                        onClick = onToggleIgnoreCase,
                        label = { Text("Ignore case") },
                    )
                    FilterChip(
                        selected = state.ignoreWhitespace,
                        onClick = onToggleIgnoreWhitespace,
                        label = { Text("Ignore spaces") },
                    )
                    FilterChip(
                        selected = state.changesOnly,
                        onClick = onToggleChangesOnly,
                        label = { Text("Changes only") },
                    )
                }
            }

            if (result != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MetricChip(
                            text = "+${result.addedLines}",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        MetricChip(
                            text = "-${result.removedLines}",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        MetricChip(text = "=${result.equalLines}")
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Kerf unified diff", result.unifiedDiff))
                                onShowMessage("Unified diff copied")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Copy diff")
                        }
                        OutlinedButton(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, result.unifiedDiff)
                                }
                                context.startActivity(Intent.createChooser(send, "Share diff"))
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Share diff")
                        }
                    }
                }

                if (displayedLines.isNotEmpty()) {
                    item {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                displayedLines.take(1_000).forEach { line ->
                                    val bg = when (line.kind) {
                                        TextDiffLineKind.ADDED -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                        TextDiffLineKind.REMOVED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                                        TextDiffLineKind.EQUAL -> MaterialTheme.colorScheme.surfaceContainerLowest
                                    }
                                    val prefix = when (line.kind) {
                                        TextDiffLineKind.ADDED -> "+"
                                        TextDiffLineKind.REMOVED -> "-"
                                        TextDiffLineKind.EQUAL -> " "
                                    }
                                    val numLabel = "${line.leftLineNumber ?: ""}".padStart(3) + ":" + "${line.rightLineNumber ?: ""}".padStart(3)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(bg)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = numLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.width(56.dp),
                                        )
                                        Text(
                                            text = "$prefix ${line.text}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurface,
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
