package io.github.nrshafi.kerf.tools.md2pdf

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.FileShareHelper
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkdownToPdfScreen(
    state: MarkdownToPdfUiState,
    onBack: () -> Unit,
    onMarkdownChange: (String) -> Unit,
    onFileNameChange: (String) -> Unit,
    onPageSizeChange: (MarkdownPageSize) -> Unit,
    onFontScaleChange: (MarkdownFontScale) -> Unit,
    onPreviewModeChange: (Boolean) -> Unit,
    onLoadFile: (Uri) -> Unit,
    onExportPdf: () -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onLoadFile(uri)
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
                title = { Text(text = stringResource(R.string.tool_md_to_pdf_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = { picker.launch(arrayOf("text/*", "application/octet-stream")) }) {
                        Text("Load file")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = !state.previewMode,
                        onClick = { onPreviewModeChange(false) },
                        label = { Text("Edit") },
                    )
                    FilterChip(
                        selected = state.previewMode,
                        onClick = { onPreviewModeChange(true) },
                        label = { Text("Preview") },
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    MetricChip(text = "${state.estimatedPages} page${if (state.estimatedPages == 1) "" else "s"}")
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                item {
                    KerfErrorCard(title = "Export failed", message = state.errorMessage)
                }
            }

            val lastExport = state.lastExport
            if (lastExport != null) {
                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("PDF exported", style = MaterialTheme.typography.titleSmall)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = lastExport.outputPath,
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MetricChip(text = "${lastExport.pageCount} pages")
                                MetricChip(text = ByteFormatter.formatDecimal(lastExport.sizeBytes))
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val intent = FileShareHelper.buildViewIntent(context, File(lastExport.outputPath))
                                        if (intent != null) {
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                Toast.makeText(context, "No PDF viewer app found", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Open")
                                }
                                Button(
                                    onClick = {
                                        val intent = FileShareHelper.buildShareIntent(context, listOf(File(lastExport.outputPath)), "Share PDF")
                                        if (intent != null) context.startActivity(intent)
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Share")
                                }
                            }
                        }
                    }
                }
            }

            if (!state.previewMode) {
                item {
                    OutlinedTextField(
                        value = state.markdownText,
                        onValueChange = onMarkdownChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp),
                        label = { Text("Markdown source") },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            } else {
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
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.parsedBlocks.forEach { block ->
                                when (block) {
                                    is MdBlock.Heading -> Text(
                                        text = block.text,
                                        style = when (block.level) {
                                            1 -> MaterialTheme.typography.headlineSmall
                                            2 -> MaterialTheme.typography.titleLarge
                                            else -> MaterialTheme.typography.titleMedium
                                        },
                                        fontWeight = FontWeight.Bold,
                                    )
                                    is MdBlock.Paragraph -> Text(
                                        text = block.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    is MdBlock.BulletItem -> Text(
                                        text = "• ${block.text}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                    is MdBlock.NumberedItem -> Text(
                                        text = "${block.number}. ${block.text}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                    is MdBlock.Blockquote -> Surface(
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = block.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontStyle = FontStyle.Italic,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(10.dp),
                                        )
                                    }
                                    is MdBlock.CodeBlock -> Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                            .padding(10.dp),
                                    ) {
                                        block.lines.forEach { codeLine ->
                                            Text(
                                                text = codeLine,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            )
                                        }
                                    }
                                    is MdBlock.HorizontalRule -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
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
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = state.fileNameStem,
                            onValueChange = onFileNameChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("Output file name (.pdf)") },
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MarkdownPageSize.entries.forEach { size ->
                                FilterChip(
                                    selected = state.pageSize == size,
                                    onClick = { onPageSizeChange(size) },
                                    label = { Text(size.label) },
                                )
                            }
                            MarkdownFontScale.entries.forEach { scale ->
                                FilterChip(
                                    selected = state.fontScale == scale,
                                    onClick = { onFontScaleChange(scale) },
                                    label = { Text(scale.label) },
                                )
                            }
                        }
                        Button(
                            onClick = onExportPdf,
                            enabled = !state.isExporting,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (state.isExporting) "Generating PDF…" else "Export PDF")
                        }
                    }
                }
            }
        }
    }
}
