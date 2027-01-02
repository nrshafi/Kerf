package io.github.nrshafi.kerf.tools.stitch

import android.net.Uri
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.KerfLoadingState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.FileShareHelper
import java.io.File

private val GAP_PRESETS = listOf(0, 8, 16, 24)
private val PADDING_PRESETS = listOf(0, 16, 32)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StitchScreen(
    state: StitchUiState,
    onBack: () -> Unit,
    onAddImages: (List<Uri>) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClearAll: () -> Unit,
    onDirectionChange: (StitchDirection) -> Unit,
    onFormatChange: (StitchOutputFormat) -> Unit,
    onBackgroundChange: (StitchBackground) -> Unit,
    onGapChange: (Int) -> Unit,
    onPaddingChange: (Int) -> Unit,
    onStitch: () -> Unit,
    onStatusMessageShown: () -> Unit,
    onHandoff: (io.github.nrshafi.kerf.core.plugin.ToolHandoff) -> Unit = {},
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) onAddImages(uris)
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
                title = { Text(text = stringResource(R.string.tool_stitch_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    if (state.items.isNotEmpty()) {
                        TextButton(onClick = onClearAll) { Text("Clear") }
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
                    OutlinedButton(
                        onClick = { picker.launch(arrayOf("image/*")) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Add images")
                    }
                    Button(
                        onClick = onStitch,
                        enabled = state.items.size >= 2 && !state.isStitching,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Stitch images")
                    }
                }
            }

            if (state.isStitching) {
                item {
                    KerfLoadingState(label = "Stitching images offline")
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                item {
                    KerfErrorCard(title = "Stitch failed", message = state.errorMessage)
                }
            }

            val output = state.output
            if (output != null) {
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
                            Text("Stitched image saved", style = MaterialTheme.typography.titleSmall)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = output.outputPath,
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MetricChip(text = "${output.width}×${output.height}")
                                MetricChip(text = ByteFormatter.formatDecimal(output.sizeBytes))
                                if (output.wasDownscaled) MetricChip(text = "Scaled to cap")
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val file = File(output.outputPath)
                                        val intent = FileShareHelper.buildViewIntent(context, file)
                                        if (intent != null) {
                                            try {
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                Toast.makeText(context, "No viewer app found", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Open")
                                }
                                Button(
                                    onClick = {
                                        val file = File(output.outputPath)
                                        val intent = FileShareHelper.buildShareIntent(context, listOf(file), "Share stitched image")
                                        if (intent != null) {
                                            context.startActivity(intent)
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Share")
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        onHandoff(io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenPrivacyRedactor(output.outputPath))
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Redact privacy")
                                }
                                OutlinedButton(
                                    onClick = {
                                        onHandoff(
                                            io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenMediaConvert(
                                                uris = listOf(output.outputPath),
                                                presetHint = "COMPRESS",
                                            ),
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Compress / Scrub")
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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StitchDirection.entries.forEach { dir ->
                                FilterChip(
                                    selected = state.direction == dir,
                                    onClick = { onDirectionChange(dir) },
                                    label = { Text(dir.label) },
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StitchOutputFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = state.outputFormat == fmt,
                                    onClick = { onFormatChange(fmt) },
                                    label = { Text(fmt.label) },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StitchBackground.entries.forEach { bg ->
                                FilterChip(
                                    selected = state.background == bg,
                                    enabled = !(state.outputFormat == StitchOutputFormat.JPEG && bg == StitchBackground.TRANSPARENT),
                                    onClick = { onBackgroundChange(bg) },
                                    label = { Text(bg.label) },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Gap", style = MaterialTheme.typography.labelMedium)
                            GAP_PRESETS.forEach { gap ->
                                FilterChip(
                                    selected = state.gapPx == gap,
                                    onClick = { onGapChange(gap) },
                                    label = { Text("${gap}px") },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Pad", style = MaterialTheme.typography.labelMedium)
                            PADDING_PRESETS.forEach { pad ->
                                FilterChip(
                                    selected = state.paddingPx == pad,
                                    onClick = { onPaddingChange(pad) },
                                    label = { Text("${pad}px") },
                                )
                            }
                        }
                        val plan = state.predictedPlan
                        if (plan != null) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MetricChip(text = "Output: ${plan.canvasWidth} × ${plan.canvasHeight} px")
                                if (plan.wasDownscaled) MetricChip(text = "Auto-scaled")
                            }
                        }
                    }
                }
            }

            if (state.items.isEmpty()) {
                item {
                    KerfEmptyState(
                        title = "Add screenshots or photos",
                        description = "Pick 2 or more images to join cleanly vertically or horizontally into Pictures/Kerf.",
                        iconRes = R.drawable.ic_stitch,
                        actionLabel = "Add images",
                        onAction = { picker.launch(arrayOf("image/*")) },
                    )
                }
            } else {
                itemsIndexed(state.items, key = { _, item -> item.uriString }) { index, item ->
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MetricChip(text = "#${index + 1}")
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${item.size.width} × ${item.size.height} px",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { onMoveItem(index, -1) },
                                enabled = index > 0,
                            ) {
                                Icon(painterResource(R.drawable.ic_arrow_up), contentDescription = "Move up")
                            }
                            IconButton(
                                onClick = { onMoveItem(index, 1) },
                                enabled = index < state.items.lastIndex,
                            ) {
                                Icon(painterResource(R.drawable.ic_arrow_down), contentDescription = "Move down")
                            }
                            IconButton(onClick = { onRemoveItem(index) }) {
                                Icon(painterResource(R.drawable.ic_close), contentDescription = "Remove")
                            }
                        }
                    }
                }
            }
        }
    }
}
