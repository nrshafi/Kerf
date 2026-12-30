package io.github.nrshafi.kerf.tools.pdfrender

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.FileShareHelper
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfRenderScreen(
    state: PdfRenderUiState,
    onBack: () -> Unit,
    onPickPdf: (String) -> Unit,
    onRangeChange: (String) -> Unit,
    onScaleChange: (PdfRenderScale) -> Unit,
    onRender: () -> Unit,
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
        if (uri != null) onPickPdf(uri.toString())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_pdf2png_title)) },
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
                    onClick = { picker.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(painter = painterResource(R.drawable.ic_pdf_image), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = if (state.selectedPdfUri == null) "Pick PDF file" else "Pick another PDF")
                }
            }

            if (state.errorMessage != null) {
                item { KerfErrorCard(title = "PDF render error", message = state.errorMessage) }
            }

            if (state.selectedPdfUri == null) {
                item {
                    KerfEmptyState(
                        title = "Render PDF pages as crisp PNGs",
                        description = "Choose a PDF, select all or specific pages (like 1-3, 5), and pick 1x, 2x, or 3x scale.",
                        iconRes = R.drawable.ic_pdf_image,
                    )
                }
            } else if (state.pageCount > 0) {
                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(text = state.pdfName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            MetricChip(text = "${state.pageCount} page(s)")
                            OutlinedTextField(
                                value = state.pageRangeSpec,
                                onValueChange = onRangeChange,
                                label = { Text(text = "Pages (blank = all)") },
                                placeholder = { Text(text = "e.g. 1-3, 5") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(text = "Render scale", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PdfRenderScale.entries.forEach { scale ->
                                    FilterChip(
                                        selected = state.scale == scale,
                                        onClick = { onScaleChange(scale) },
                                        label = { Text(text = scale.label) },
                                    )
                                }
                            }
                            Button(
                                onClick = onRender,
                                enabled = !state.isRendering,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(text = if (state.isRendering) "Rendering..." else "Render PNG pages")
                            }
                            if (state.isRendering && state.totalSelectedPages > 0) {
                                LinearProgressIndicator(
                                    progress = { state.currentPage.toFloat() / state.totalSelectedPages.toFloat() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    text = "Page ${state.currentPage} of ${state.totalSelectedPages}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            state.summary?.let { summary ->
                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(containerColor = semantic.savingsContainer.copy(alpha = 0.4f)),
                        border = BorderStroke(1.dp, semantic.savings.copy(alpha = 0.4f)),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Rendered ${summary.outputFiles.size} PNG(s) · ${ByteFormatter.formatDecimal(summary.totalBytes)}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = summary.outputDirPath,
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            OutlinedButton(
                                onClick = {
                                    val intent = FileShareHelper.buildShareIntent(
                                        context,
                                        summary.outputFiles.take(20).map { File(it) },
                                        "Share rendered PNGs",
                                    )
                                    if (intent != null) context.startActivity(intent)
                                },
                            ) {
                                Text(text = "Share PNGs")
                            }
                        }
                    }
                }
            }
        }
    }
}
