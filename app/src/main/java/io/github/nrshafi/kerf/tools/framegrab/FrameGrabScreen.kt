package io.github.nrshafi.kerf.tools.framegrab

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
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
import kotlin.math.abs
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrameGrabScreen(
    state: FrameGrabUiState,
    onBack: () -> Unit,
    onPickVideo: (Uri) -> Unit,
    onSeekTo: (Long) -> Unit,
    onNudgeBy: (Long) -> Unit,
    onExportFrame: () -> Unit,
    onStatusMessageShown: () -> Unit,
    onHandoff: (io.github.nrshafi.kerf.core.plugin.ToolHandoff) -> Unit = {},
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onPickVideo(uri)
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
                title = { Text(text = stringResource(R.string.tool_frame_grab_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    if (state.video != null) {
                        IconButton(onClick = { picker.launch(arrayOf("video/*")) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_video),
                                contentDescription = "Pick another video",
                            )
                        }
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
            if (state.isLoadingVideo) {
                item {
                    KerfLoadingState(label = "Opening video metadata")
                }
            }

            if (!state.errorMessage.isNullOrBlank()) {
                item {
                    KerfErrorCard(title = "Frame grab failed", message = state.errorMessage)
                }
            }

            val video = state.video
            if (video == null && !state.isLoadingVideo) {
                item {
                    KerfEmptyState(
                        title = "Pick a local video",
                        description = "Scrub to any moment and export a full-resolution lossless PNG frame to Pictures/Kerf.",
                        iconRes = R.drawable.ic_frame_grab,
                        actionLabel = "Pick video",
                        onAction = { picker.launch(arrayOf("video/*")) },
                    )
                }
            } else if (video != null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = video.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        MetricChip(text = "${video.width}×${video.height}")
                        MetricChip(text = VideoFrameTimeMath.formatTimestamp(video.durationMs))
                    }
                }

                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(260.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                            contentAlignment = Alignment.Center,
                        ) {
                            val bmp = state.previewBitmap
                            if (bmp != null && !bmp.isRecycled) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Video frame preview",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit,
                                )
                            } else {
                                Text(
                                    text = "Preview unavailable at this timestamp",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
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
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Timestamp",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Text(
                                    text = VideoFrameTimeMath.formatTimestamp(state.currentTimestampMs),
                                    style = LocalKerfTypography.current.monoPath,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            val maxMs = video.durationMs.coerceAtLeast(1L).toFloat()
                            val sliderState = rememberSliderState(
                                value = state.currentTimestampMs.toFloat().coerceIn(0f, maxMs),
                                trackRange = 0f..maxMs,
                            )
                            LaunchedEffect(state.currentTimestampMs, maxMs) {
                                val target = state.currentTimestampMs.toFloat().coerceIn(0f, maxMs)
                                if (abs(sliderState.value - target) > 1f) {
                                    sliderState.value = target
                                }
                            }
                            Slider(
                                state = sliderState,
                                onValueChange = { newValue ->
                                    sliderState.value = newValue
                                    onSeekTo(newValue.roundToLong())
                                },
                                enabled = video.durationMs > 0L,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { onNudgeBy(-1_000L) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text("-1s")
                                }
                                OutlinedButton(
                                    onClick = { onNudgeBy(-100L) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text("-100ms")
                                }
                                OutlinedButton(
                                    onClick = { onNudgeBy(100L) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text("+100ms")
                                }
                                OutlinedButton(
                                    onClick = { onNudgeBy(1_000L) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 4.dp),
                                ) {
                                    Text("+1s")
                                }
                            }

                            Button(
                                onClick = onExportFrame,
                                enabled = !state.isExporting,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (state.isExporting) "Exporting…" else "Export full-res PNG")
                            }
                        }
                    }
                }

                if (state.grabbedFrames.isNotEmpty()) {
                    item {
                        Text(
                            text = "Saved in this session (${state.grabbedFrames.size})",
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    items(state.grabbedFrames, key = { it.outputPath }) { frame ->
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = File(frame.outputPath).name,
                                    style = LocalKerfTypography.current.monoPath,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MetricChip(text = VideoFrameTimeMath.formatTimestamp(frame.timestampMs))
                                    MetricChip(text = "${frame.width}×${frame.height}")
                                    MetricChip(text = ByteFormatter.formatDecimal(frame.sizeBytes))
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val intent = FileShareHelper.buildViewIntent(context, File(frame.outputPath))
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
                                            val intent = FileShareHelper.buildShareIntent(context, listOf(File(frame.outputPath)), "Share frame")
                                            if (intent != null) context.startActivity(intent)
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
                                            onHandoff(io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenPrivacyRedactor(frame.outputPath))
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text("Redact privacy")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            onHandoff(
                                                io.github.nrshafi.kerf.core.plugin.ToolHandoff.OpenMediaConvert(
                                                    uris = listOf(frame.outputPath),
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
            }
        }
    }
}
