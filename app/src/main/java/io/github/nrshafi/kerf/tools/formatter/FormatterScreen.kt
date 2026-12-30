package io.github.nrshafi.kerf.tools.formatter

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatterScreen(
    state: FormatterUiState,
    onBack: () -> Unit,
    onFormatChange: (DataFormatKind) -> Unit,
    onInputChange: (String) -> Unit,
    onLoadFile: (String) -> Unit,
    onFormatPretty: () -> Unit,
    onMinify: () -> Unit,
    onCsvToJson: () -> Unit,
    onClear: () -> Unit,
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

    val openFile = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onLoadFile(uri.toString())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_formatter_title)) },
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
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DataFormatKind.entries.forEach { kind ->
                        FilterChip(
                            selected = state.selectedFormat == kind,
                            onClick = { onFormatChange(kind) },
                            label = { Text(text = kind.label) },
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
                        OutlinedTextField(
                            value = state.rawInput,
                            onValueChange = onInputChange,
                            placeholder = { Text(text = "Paste JSON, XML, or CSV...") },
                            minLines = 5,
                            maxLines = 10,
                            textStyle = LocalKerfTypography.current.monoPath,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    if (text.isNotBlank()) onInputChange(text) else onShowMessage("Clipboard is empty")
                                },
                            ) { Text(text = "Paste") }
                            TextButton(onClick = { openFile.launch(arrayOf("application/json", "application/xml", "text/*")) }) {
                                Text(text = "Load file")
                            }
                            TextButton(onClick = onClear, enabled = state.rawInput.isNotEmpty()) {
                                Text(text = "Clear")
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(onClick = onFormatPretty, enabled = state.rawInput.isNotBlank()) {
                                Text(text = "Pretty")
                            }
                            OutlinedButton(onClick = onMinify, enabled = state.rawInput.isNotBlank()) {
                                Text(text = "Minify")
                            }
                            val effective = StructuredFormatterEngine.detectFormat(state.rawInput, state.selectedFormat)
                            if (effective == DataFormatKind.CSV && state.rawInput.isNotBlank()) {
                                OutlinedButton(onClick = onCsvToJson) {
                                    Text(text = "CSV → JSON")
                                }
                            }
                        }
                    }
                }
            }

            state.result?.let { res ->
                item {
                    if (!res.isValid && res.errorMessage != null) {
                        KerfErrorCard(title = "${res.detectedFormat.label} issue", message = res.errorMessage)
                    }
                }
                if (res.formatted.isNotEmpty()) {
                    item {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    MetricChip(
                                        text = res.detectedFormat.label,
                                        containerColor = if (res.isValid) semantic.savingsContainer else MaterialTheme.colorScheme.errorContainer,
                                        contentColor = if (res.isValid) semantic.savings else MaterialTheme.colorScheme.error,
                                    )
                                    Row {
                                        TextButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Formatted data", res.formatted))
                                                onShowMessage("Copied formatted output")
                                            },
                                        ) { Text(text = "Copy") }
                                        TextButton(
                                            onClick = {
                                                val share = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, res.formatted)
                                                }
                                                context.startActivity(Intent.createChooser(share, "Share output"))
                                            },
                                        ) { Text(text = "Share") }
                                    }
                                }
                                if (res.statsSummary.isNotBlank()) {
                                    Text(
                                        text = res.statsSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = res.formatted,
                                    style = LocalKerfTypography.current.monoPath,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                )
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}
