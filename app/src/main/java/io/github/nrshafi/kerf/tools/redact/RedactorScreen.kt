package io.github.nrshafi.kerf.tools.redact

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.KerfLoadingState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.FileShareHelper
import java.io.File
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RedactorScreen(
    state: RedactorUiState,
    onBack: () -> Unit,
    onPickImage: (String) -> Unit,
    onStyleChange: (RedactionStyle) -> Unit,
    onAddBox: (NormalizedRect) -> Unit,
    onUndoBox: () -> Unit,
    onClearBoxes: () -> Unit,
    onExport: () -> Unit,
    onStatusMessageShown: () -> Unit,
    onHandoff: (io.github.nrshafi.kerf.core.plugin.ToolHandoff) -> Unit = {},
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
        if (uri != null) onPickImage(uri.toString())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_redactor_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { picker.launch(arrayOf("image/*")) }) {
                        Icon(painter = painterResource(R.drawable.ic_image), contentDescription = "Pick image")
                    }
                    IconButton(onClick = onUndoBox, enabled = state.boxes.isNotEmpty()) {
                        Icon(painter = painterResource(R.drawable.ic_undo), contentDescription = "Undo last box")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (state.previewBitmap != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onClearBoxes, enabled = state.boxes.isNotEmpty()) {
                            Text(text = "Clear (${state.boxes.size})")
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        Button(
                            onClick = onExport,
                            enabled = state.boxes.isNotEmpty() && !state.isExporting,
                        ) {
                            Text(text = if (state.isExporting) "Exporting..." else "Export clean copy")
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.errorMessage != null) {
                KerfErrorCard(title = "Redactor error", message = state.errorMessage)
            }

            state.exportSummary?.let { summary ->
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.outlinedCardColors(containerColor = semantic.savingsContainer.copy(alpha = 0.4f)),
                    border = BorderStroke(1.dp, semantic.savings.copy(alpha = 0.4f)),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column {
                            Text(
                                text = "Saved ${File(summary.outputPath).name}",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${summary.boxCount} region(s) · ${ByteFormatter.formatDecimal(summary.sizeBytes)} · EXIF stripped",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    onHandoff(
                                        io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenImagesToPdf(
                                            listOf(summary.outputPath),
                                        ),
                                    )
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = "Export to PDF")
                            }
                            OutlinedButton(
                                onClick = {
                                    val intent = FileShareHelper.buildShareIntent(context, listOf(File(summary.outputPath)), "Share redacted image")
                                    if (intent != null) context.startActivity(intent)
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = "Share")
                            }
                        }
                    }
                }
            }

            if (state.isLoading) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    KerfLoadingState(label = "Loading image...")
                }
            } else if (state.previewBitmap == null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    KerfEmptyState(
                        title = "Redact sensitive details offline",
                        description = "Drag rectangles over faces, plates, addresses, or receipts. Exports a clean EXIF-free PNG without touching the original.",
                        iconRes = R.drawable.ic_redact,
                        actionLabel = "Pick image",
                        onAction = { picker.launch(arrayOf("image/*")) },
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RedactionStyle.entries.forEach { style ->
                        FilterChip(
                            selected = state.activeStyle == style,
                            onClick = { onStyleChange(style) },
                            label = { Text(text = style.label) },
                        )
                    }
                }
                Text(
                    text = "Drag across the image to mark a region.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.Center,
                ) {
                    val density = LocalDensity.current
                    val containerW = with(density) { maxWidth.toPx() }
                    val containerH = with(density) { maxHeight.toPx() }
                    val imgW = state.imageWidth.coerceAtLeast(1).toFloat()
                    val imgH = state.imageHeight.coerceAtLeast(1).toFloat()
                    val scale = min(containerW / imgW, containerH / imgH)
                    val fitW = imgW * scale
                    val fitH = imgH * scale
                    val fitWdp = with(density) { fitW.toDp() }
                    val fitHdp = with(density) { fitH.toDp() }

                    var dragStart by remember { mutableStateOf<Offset?>(null) }
                    var dragEnd by remember { mutableStateOf<Offset?>(null) }
                    val accentColor = MaterialTheme.colorScheme.primary

                    Box(
                        modifier = Modifier
                            .size(width = fitWdp, height = fitHdp)
                            .pointerInput(state.activeStyle, fitW, fitH) {
                                detectDragGestures(
                                    onDragStart = { pos ->
                                        dragStart = pos
                                        dragEnd = pos
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        dragEnd = change.position
                                    },
                                    onDragEnd = {
                                        val s = dragStart
                                        val e = dragEnd
                                        if (s != null && e != null) {
                                            RedactionMath.normalizeDragRect(s.x, s.y, e.x, e.y, fitW, fitH)?.let {
                                                onAddBox(it)
                                            }
                                        }
                                        dragStart = null
                                        dragEnd = null
                                    },
                                    onDragCancel = {
                                        dragStart = null
                                        dragEnd = null
                                    },
                                )
                            },
                    ) {
                        Image(
                            bitmap = state.previewBitmap,
                            contentDescription = state.displayName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            state.boxes.forEach { box ->
                                val tl = Offset(box.rect.left * size.width, box.rect.top * size.height)
                                val sz = Size(
                                    (box.rect.right - box.rect.left) * size.width,
                                    (box.rect.bottom - box.rect.top) * size.height,
                                )
                                val fill = when (box.style) {
                                    RedactionStyle.SOLID_BLACK -> Color.Black
                                    RedactionStyle.PIXELATE -> Color(0xCC263238)
                                    RedactionStyle.BLUR -> Color(0xAA455A64)
                                }
                                drawRect(color = fill, topLeft = tl, size = sz)
                                drawRect(color = accentColor, topLeft = tl, size = sz, style = Stroke(width = 2f))
                            }
                            val s = dragStart
                            val e = dragEnd
                            if (s != null && e != null) {
                                val r = RedactionMath.normalizeDragRect(s.x, s.y, e.x, e.y, size.width, size.height)
                                if (r != null) {
                                    val tl = Offset(r.left * size.width, r.top * size.height)
                                    val sz = Size(
                                        (r.right - r.left) * size.width,
                                        (r.bottom - r.top) * size.height,
                                    )
                                    drawRect(color = accentColor.copy(alpha = 0.25f), topLeft = tl, size = sz)
                                    drawRect(color = accentColor, topLeft = tl, size = sz, style = Stroke(width = 3f))
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        }
    }
}
