package io.github.nrshafi.kerf.tools.img2pdf

import android.content.ActivityNotFoundException
import android.widget.Toast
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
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
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.FileShareHelper
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImagesToPdfScreen(
    state: ImagesToPdfUiState,
    onBack: () -> Unit,
    onAddImages: (List<String>) -> Unit,
    onMoveImage: (Int, Int) -> Unit,
    onRemoveImage: (String) -> Unit,
    onPagePresetChange: (PdfPagePreset) -> Unit,
    onMarginPresetChange: (PdfMarginPreset) -> Unit,
    onQualityChange: (Int) -> Unit,
    onOutputNameChange: (String) -> Unit,
    onBuildPdf: () -> Unit,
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
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onAddImages(uris.map { it.toString() })
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_img2pdf_title)) },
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
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = state.outputFileName,
                            onValueChange = onOutputNameChange,
                            label = { Text(text = "PDF filename") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(text = "Page size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PdfPagePreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = state.pagePreset == preset,
                                    onClick = { onPagePresetChange(preset) },
                                    label = { Text(text = preset.label) },
                                )
                            }
                        }
                        Text(text = "Margins", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PdfMarginPreset.entries.forEach { margin ->
                                FilterChip(
                                    selected = state.marginPreset == margin,
                                    onClick = { onMarginPresetChange(margin) },
                                    label = { Text(text = margin.label) },
                                )
                            }
                        }
                        Text(
                            text = if (state.jpegQuality >= 95) "Image compression: Lossless" else "JPEG quality: ${state.jpegQuality}%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        val qualitySliderState = rememberSliderState(
                            value = state.jpegQuality.toFloat(),
                            trackRange = 50f..95f,
                        )
                        LaunchedEffect(state.jpegQuality) {
                            if (qualitySliderState.value.roundToInt() != state.jpegQuality) {
                                qualitySliderState.value = state.jpegQuality.toFloat()
                            }
                        }
                        Slider(
                            state = qualitySliderState,
                            onValueChange = { newValue ->
                                qualitySliderState.value = newValue
                                onQualityChange(newValue.roundToInt())
                            },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { picker.launch(arrayOf("image/*")) }) {
                                Text(text = "Add images")
                            }
                            Button(
                                onClick = onBuildPdf,
                                enabled = state.images.isNotEmpty() && !state.isBuilding,
                            ) {
                                Text(text = if (state.isBuilding) "Building..." else "Create PDF (${state.images.size})")
                            }
                        }
                        if (state.isBuilding && state.totalPages > 0) {
                            LinearProgressIndicator(
                                progress = { state.currentPage.toFloat() / state.totalPages.toFloat() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "Page ${state.currentPage} of ${state.totalPages}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (state.errorMessage != null) {
                item { KerfErrorCard(title = "PDF creation failed", message = state.errorMessage) }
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
                                text = "PDF ready (${summary.pageCount} pages · ${ByteFormatter.formatDecimal(summary.sizeBytes)})",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = summary.outputPath,
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val intent = FileShareHelper.buildShareIntent(
                                            context,
                                            listOf(File(summary.outputPath)),
                                            "Share PDF",
                                        )
                                        if (intent != null) context.startActivity(intent)
                                    },
                                ) {
                                    Text(text = "Share PDF")
                                }
                                OutlinedButton(
                                    onClick = {
                                        val intent = FileShareHelper.buildViewIntent(context, File(summary.outputPath))
                                        if (intent != null) {
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: ActivityNotFoundException) {
                                                Toast.makeText(context, "No PDF viewer installed", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                ) {
                                    Text(text = "Open")
                                }
                            }
                        }
                    }
                }
            }

            if (state.images.isEmpty()) {
                item {
                    KerfEmptyState(
                        title = "Add images to combine into a PDF",
                        description = "Reorder pages cleanly, pick A4/Letter/Fit, and adjust compression completely offline.",
                        iconRes = R.drawable.ic_pdf_add,
                    )
                }
            } else {
                itemsIndexed(state.images, key = { _, item -> item.uriString }) { index, entry ->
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
                            Icon(
                                painter = painterResource(R.drawable.ic_image),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${index + 1}. ${entry.displayName}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (entry.sizeBytes > 0L) {
                                    Text(
                                        text = ByteFormatter.formatDecimal(entry.sizeBytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(onClick = { onMoveImage(index, -1) }, enabled = index > 0) {
                                Icon(painter = painterResource(R.drawable.ic_arrow_up), contentDescription = "Move up")
                            }
                            IconButton(onClick = { onMoveImage(index, 1) }, enabled = index < state.images.lastIndex) {
                                Icon(painter = painterResource(R.drawable.ic_arrow_down), contentDescription = "Move down")
                            }
                            IconButton(onClick = { onRemoveImage(entry.uriString) }) {
                                Icon(painter = painterResource(R.drawable.ic_close), contentDescription = "Remove")
                            }
                        }
                    }
                }
            }
            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}
