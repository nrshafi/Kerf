package io.github.nrshafi.kerf.tools.media

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.designsystem.PermissionBannerCard
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaScreen(
    state: MediaUiState,
    onBack: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onFilesPicked: (List<String>) -> Unit,
    onRemoveInput: (String) -> Unit,
    onImageModeChange: (ImageOperationMode) -> Unit,
    onImageFormatChange: (ImageOutputFormat) -> Unit,
    onImageQualityChange: (Int) -> Unit,
    onImageResizeChange: (ImageResizeCap) -> Unit,
    onVideoPresetChange: (VideoAudioPreset) -> Unit,
    onVideoResolutionChange: (VideoResolutionCap) -> Unit,
    onOverwriteChange: (Boolean) -> Unit,
    onStartConversion: () -> Unit,
    onCancelConversion: () -> Unit,
    onDone: () -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onFilesPicked(uris.map { it.toString() })
        }
    }

    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        onRefreshPermissions()
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onStatusMessageShown()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = "Media & EXIF") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (state.inputs.isNotEmpty() && !state.isProcessing && state.summary == null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 2.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = { pickerLauncher.launch(arrayOf("image/*", "video/*", "audio/*")) },
                        ) {
                            Text(text = "Replace")
                        }
                        Button(
                            onClick = onStartConversion,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "Process ${state.inputs.size} file(s)")
                        }
                    }
                }
            }
        },
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!state.hasMediaReadPermission && state.inputs.isEmpty()) {
                item {
                    PermissionBannerCard(
                        title = "Media permission optional",
                        description = "You can pick files directly anytime, or grant media read access for broader gallery integration.",
                        actionLabel = "Allow media",
                        onAction = {
                            mediaPermissionLauncher.launch(StoragePermissionHelper.requiredMediaPermissions())
                        },
                    )
                }
            }

            state.progress?.let { progress ->
                item {
                    ProgressCard(progress = progress, onCancel = onCancelConversion)
                }
            }

            state.summary?.let { summary ->
                item {
                    SummaryCard(
                        summary = summary,
                        onShareOutputs = { shareOutputs(context, summary.outputUrisOrPaths) },
                        onDone = onDone,
                    )
                }
            }

            if (state.inputs.isEmpty() && !state.isProcessing && state.summary == null) {
                item {
                    KerfEmptyState(
                        title = "Select photos, videos, or audio",
                        description = "Strip EXIF/GPS tags or convert offline into Pictures/Kerf, Movies/Kerf, or Music/Kerf without touching originals.",
                        iconRes = R.drawable.ic_media,
                        actionLabel = "Choose media files",
                        onAction = { pickerLauncher.launch(arrayOf("image/*", "video/*", "audio/*")) },
                    )
                }
            } else if (state.summary == null) {
                if (state.hasImages && state.totalSensitiveTags > 0) {
                    item {
                        ExifPrivacyPreviewCard(inputs = state.inputs)
                    }
                }

                if (state.hasImages) {
                    item {
                        ImageOptionsCard(
                            mode = state.imageMode,
                            format = state.imageFormat,
                            quality = state.imageQuality,
                            resizeCap = state.imageResizeCap,
                            onModeChange = onImageModeChange,
                            onFormatChange = onImageFormatChange,
                            onQualityChange = onImageQualityChange,
                            onResizeChange = onImageResizeChange,
                        )
                    }
                }

                if (state.hasVideoOrAudio) {
                    item {
                        VideoAudioOptionsCard(
                            preset = state.videoAudioPreset,
                            resolutionCap = state.videoResolutionCap,
                            onPresetChange = onVideoPresetChange,
                            onResolutionChange = onVideoResolutionChange,
                        )
                    }
                }

                item {
                    OutputPolicyCard(
                        overwriteOriginal = state.overwriteOriginal,
                        canOverwrite = state.canOverwriteSelection,
                        disabledReason = state.overwriteDisabledReason,
                        onOverwriteChange = onOverwriteChange,
                    )
                }

                item {
                    Text(
                        text = "Selected files (${state.inputs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                items(items = state.inputs, key = { it.uriString }) { item ->
                    SelectedMediaRow(
                        item = item,
                        onRemove = { onRemoveInput(item.uriString) },
                        enabled = !state.isProcessing,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExifPrivacyPreviewCard(inputs: List<MediaInputItem>) {
    val images = inputs.filter { it.kind == MediaKind.IMAGE }
    val gpsCount = images.count { it.exifSummary?.hasGps == true }
    val deviceCount = images.count { it.exifSummary?.hasDeviceInfo == true }
    val timeCount = images.count { it.exifSummary?.hasTimestamp == true }
    val totalTags = images.sumOf { it.exifSummary?.sensitiveTagCount ?: 0 }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$totalTags sensitive EXIF tag(s) detected",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (gpsCount > 0) MetricChip(text = "GPS: $gpsCount")
                if (deviceCount > 0) MetricChip(text = "Device: $deviceCount")
                if (timeCount > 0) MetricChip(text = "Timestamp: $timeCount")
            }
        }
    }
}

@Composable
private fun ImageOptionsCard(
    mode: ImageOperationMode,
    format: ImageOutputFormat,
    quality: Int,
    resizeCap: ImageResizeCap,
    onModeChange: (ImageOperationMode) -> Unit,
    onFormatChange: (ImageOutputFormat) -> Unit,
    onQualityChange: (Int) -> Unit,
    onResizeChange: (ImageResizeCap) -> Unit,
) {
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
                text = "Image options",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ImageOperationMode.entries.forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = { onModeChange(option) },
                        label = { Text(text = option.label) },
                    )
                }
            }
            if (mode == ImageOperationMode.CONVERT_COMPRESS) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Format",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImageOutputFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = format == fmt,
                            onClick = { onFormatChange(fmt) },
                            label = { Text(text = fmt.label) },
                        )
                    }
                }
                if (format != ImageOutputFormat.PNG && format != ImageOutputFormat.WEBP_LOSSLESS) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Quality: $quality%",
                        style = LocalKerfTypography.current.monoMetric,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val sliderState = androidx.compose.material3.rememberSliderState(
                        value = quality.toFloat(),
                        trackRange = 10f..100f,
                    )
                    LaunchedEffect(quality) {
                        if (sliderState.value.toInt() != quality) {
                            sliderState.value = quality.toFloat()
                        }
                    }
                    Slider(
                        state = sliderState,
                        onValueChange = { newValue ->
                            sliderState.value = newValue
                            onQualityChange(newValue.toInt())
                        },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Max dimension",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImageResizeCap.entries.forEach { cap ->
                        FilterChip(
                            selected = resizeCap == cap,
                            onClick = { onResizeChange(cap) },
                            label = { Text(text = cap.label) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoAudioOptionsCard(
    preset: VideoAudioPreset,
    resolutionCap: VideoResolutionCap,
    onPresetChange: (VideoAudioPreset) -> Unit,
    onResolutionChange: (VideoResolutionCap) -> Unit,
) {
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
                text = "Video & audio preset",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VideoAudioPreset.entries.forEach { item ->
                    FilterChip(
                        selected = preset == item,
                        onClick = { onPresetChange(item) },
                        label = { Text(text = item.label) },
                    )
                }
            }
            if (!preset.isAudioOnly) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Resolution cap",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoResolutionCap.entries.forEach { cap ->
                        FilterChip(
                            selected = resolutionCap == cap,
                            onClick = { onResolutionChange(cap) },
                            label = { Text(text = cap.label) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputPolicyCard(
    overwriteOriginal: Boolean,
    canOverwrite: Boolean,
    disabledReason: String?,
    onOverwriteChange: (Boolean) -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Overwrite original",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = disabledReason
                            ?: "Default saves copies to Pictures/Kerf, Movies/Kerf, or Music/Kerf",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = overwriteOriginal && canOverwrite,
                    enabled = canOverwrite,
                    onCheckedChange = onOverwriteChange,
                )
            }
        }
    }
}

@Composable
private fun SelectedMediaRow(
    item: MediaInputItem,
    onRemove: () -> Unit,
    enabled: Boolean,
) {
    val iconRes = when (item.kind) {
        MediaKind.IMAGE -> R.drawable.ic_image
        MediaKind.VIDEO -> R.drawable.ic_video
        MediaKind.AUDIO -> R.drawable.ic_audio
    }
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = buildString {
                    append(ByteFormatter.formatDecimal(item.sizeBytes))
                    val tagCount = item.exifSummary?.sensitiveTagCount ?: 0
                    if (tagCount > 0) append(" · $tagCount EXIF tag(s)")
                }
                Text(
                    text = subtitle,
                    style = LocalKerfTypography.current.monoPath,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRemove, enabled = enabled) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = "Remove ${item.displayName}",
                )
            }
        }
    }
}

@Composable
private fun ProgressCard(
    progress: MediaConversionProgress,
    onCancel: () -> Unit,
) {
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
                text = "Processing ${progress.currentIndex} of ${progress.totalCount}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = progress.currentFileName,
                style = LocalKerfTypography.current.monoPath,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (progress.percent > 0) {
                LinearProgressIndicator(
                    progress = { progress.percent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${progress.percent}%",
                    style = LocalKerfTypography.current.monoMetric,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onCancel) {
                Text(text = "Cancel")
            }
        }
    }
}

@Composable
private fun SummaryCard(
    summary: BatchConversionSummary,
    onShareOutputs: () -> Unit,
    onDone: () -> Unit,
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
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Completed ${summary.succeededCount} file(s)",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (summary.succeededCount > 0) {
                Spacer(modifier = Modifier.height(8.dp))
                MetricChip(
                    text = ByteFormatter.formatSavings(summary.totalInputBytes, summary.totalOutputBytes),
                    containerColor = semantic.savingsContainer,
                    contentColor = semantic.savings,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "${ByteFormatter.formatDecimal(summary.totalInputBytes)} -> ${ByteFormatter.formatDecimal(summary.totalOutputBytes)}",
                    style = LocalKerfTypography.current.monoMetric,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (summary.failedCount > 0) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(modifier = Modifier.height(8.dp))
                summary.results.filter { !it.succeeded }.forEach { failed ->
                    Text(
                        text = "${failed.sourceName}: ${failed.errorMessage}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (summary.outputUrisOrPaths.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onShareOutputs,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Share outputs")
                    }
                }
                Button(
                    onClick = onDone,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Done")
                }
            }
        }
    }
}

private fun shareOutputs(context: Context, paths: List<String>) {
    val uris = ArrayList<Uri>()
    for (path in paths) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))
            uris.add(uri)
        } catch (_: IllegalArgumentException) {
            // Skip any path outside configured FileProvider roots.
        }
    }
    if (uris.isEmpty()) return

    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uris.first())
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share converted files"))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app available to share files", Toast.LENGTH_SHORT).show()
    }
}
