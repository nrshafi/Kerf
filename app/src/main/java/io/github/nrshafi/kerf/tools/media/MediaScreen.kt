package io.github.nrshafi.kerf.tools.media

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.designsystem.PermissionBannerCard
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    onStripIccChange: (Boolean) -> Unit,
    onExifSubModeChange: (ExifEditSubMode) -> Unit,
    onUpdateExifDraft: ((EditableExifSnapshot) -> EditableExifSnapshot) -> Unit,
    onClearExifGps: () -> Unit,
    onUpdateBatchShiftSpec: ((ExifDateShiftSpec) -> ExifDateShiftSpec) -> Unit,
    onSetFixedBaseNow: () -> Unit,
    onVideoPresetChange: (VideoAudioPreset) -> Unit,
    onVideoResolutionChange: (VideoResolutionCap) -> Unit,
    onVideoTargetSizeChange: (VideoTargetSizePreset) -> Unit,
    onMuteVideoChange: (Boolean) -> Unit,
    onTrimRangeChange: (Long, Long) -> Unit,
    onResetTrim: () -> Unit,
    onToneMapHdrChange: (Boolean) -> Unit,
    onOverwriteChange: (Boolean) -> Unit,
    onStartConversion: () -> Unit,
    onCancelConversion: () -> Unit,
    onRetrySmaller: () -> Unit,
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
        containerColor = MaterialTheme.colorScheme.background,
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
                        val ctaLabel = when {
                            state.imageMode == ImageOperationMode.EDIT_SHIFT && state.hasImages -> {
                                if (state.exifSubMode == ExifEditSubMode.SINGLE_EDIT && state.imageInputs.size == 1) {
                                    "Save EXIF"
                                } else {
                                    "Shift ${state.imageInputs.size} date(s)"
                                }
                            }
                            else -> "Process ${state.inputs.size} file(s)"
                        }
                        Button(
                            onClick = onStartConversion,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = ctaLabel)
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
                        onShareCleaned = { shareCleanedOutputs(context, summary.outputUrisOrPaths) },
                        onOpenFolder = { openOutputFolder(context, summary.outputUrisOrPaths) },
                        onRetrySmaller = onRetrySmaller,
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
                if (state.hasAnyPrivacyMetadata) {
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
                            stripIccProfile = state.stripIccProfile,
                            imageCount = state.imageInputs.size,
                            exifSubMode = state.exifSubMode,
                            exifDraft = state.exifDraft,
                            exifDateError = state.exifDateError,
                            exifGpsError = state.exifGpsError,
                            batchShiftSpec = state.batchShiftSpec,
                            batchShiftPreviews = state.batchShiftPreviews,
                            onModeChange = onImageModeChange,
                            onFormatChange = onImageFormatChange,
                            onQualityChange = onImageQualityChange,
                            onResizeChange = onImageResizeChange,
                            onStripIccChange = onStripIccChange,
                            onExifSubModeChange = onExifSubModeChange,
                            onUpdateExifDraft = onUpdateExifDraft,
                            onClearExifGps = onClearExifGps,
                            onUpdateBatchShiftSpec = onUpdateBatchShiftSpec,
                            onSetFixedBaseNow = onSetFixedBaseNow,
                        )
                    }
                }

                if (state.hasVideoOrAudio) {
                    item {
                        VideoAudioOptionsCard(
                            preset = state.videoAudioPreset,
                            resolutionCap = state.videoResolutionCap,
                            targetSizePreset = state.videoTargetSizePreset,
                            muteVideo = state.muteVideo,
                            singleVideoDurationMs = state.singleVideoForTrim?.durationMs ?: 0L,
                            trimStartMs = state.trimStartMs,
                            trimEndMs = state.trimEndMs,
                            toneMapHdrToSdr = state.toneMapHdrToSdr,
                            onPresetChange = onVideoPresetChange,
                            onResolutionChange = onVideoResolutionChange,
                            onTargetSizeChange = onVideoTargetSizeChange,
                            onMuteVideoChange = onMuteVideoChange,
                            onTrimRangeChange = onTrimRangeChange,
                            onResetTrim = onResetTrim,
                            onToneMapHdrChange = onToneMapHdrChange,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExifPrivacyPreviewCard(inputs: List<MediaInputItem>) {
    val images = inputs.filter { it.exifSummary != null }
    val gpsCount = images.count { it.exifSummary?.hasGps == true }
    val deviceCount = images.count { it.exifSummary?.hasDeviceInfo == true }
    val timeCount = images.count { it.exifSummary?.hasTimestamp == true }
    val thumbCount = images.count { it.exifSummary?.hasEmbeddedThumbnail == true }
    val xmpCount = images.count { it.exifSummary?.hasXmp == true }
    val iptcCount = images.count { it.exifSummary?.hasIptc == true }
    val textCount = images.count { it.exifSummary?.hasCommentOrText == true }
    val trailingCount = images.count { it.exifSummary?.hasTrailingData == true }
    val iccCount = images.count { it.exifSummary?.hasIccProfile == true }
    val totalTags = images.sumOf { it.exifSummary?.sensitiveTagCount ?: 0 }
    val totalMetaBytes = images.sumOf { it.exifSummary?.metadataBytes ?: 0L }

    val headline = when {
        totalTags > 0 && totalMetaBytes > 0L -> "$totalTags sensitive tag(s) · ${ByteFormatter.formatDecimal(totalMetaBytes)} metadata"
        totalTags > 0 -> "$totalTags sensitive EXIF tag(s) detected"
        totalMetaBytes > 0L -> "${ByteFormatter.formatDecimal(totalMetaBytes)} container metadata detected"
        else -> "Container metadata detected"
    }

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
                    text = headline,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (gpsCount > 0) MetricChip(text = "GPS: $gpsCount")
                if (deviceCount > 0) MetricChip(text = "Device: $deviceCount")
                if (timeCount > 0) MetricChip(text = "Timestamp: $timeCount")
                if (thumbCount > 0) MetricChip(text = "Thumbnail: $thumbCount")
                if (xmpCount > 0) MetricChip(text = "XMP: $xmpCount")
                if (iptcCount > 0) MetricChip(text = "IPTC: $iptcCount")
                if (textCount > 0) MetricChip(text = "Text/Comment: $textCount")
                if (trailingCount > 0) MetricChip(text = "Trailing data: $trailingCount")
                if (iccCount > 0) MetricChip(text = "ICC profile: $iccCount")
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
    stripIccProfile: Boolean,
    imageCount: Int,
    exifSubMode: ExifEditSubMode,
    exifDraft: EditableExifSnapshot?,
    exifDateError: String?,
    exifGpsError: String?,
    batchShiftSpec: ExifDateShiftSpec,
    batchShiftPreviews: List<ShiftPreviewItem>,
    onModeChange: (ImageOperationMode) -> Unit,
    onFormatChange: (ImageOutputFormat) -> Unit,
    onQualityChange: (Int) -> Unit,
    onResizeChange: (ImageResizeCap) -> Unit,
    onStripIccChange: (Boolean) -> Unit,
    onExifSubModeChange: (ExifEditSubMode) -> Unit,
    onUpdateExifDraft: ((EditableExifSnapshot) -> EditableExifSnapshot) -> Unit,
    onClearExifGps: () -> Unit,
    onUpdateBatchShiftSpec: ((ExifDateShiftSpec) -> ExifDateShiftSpec) -> Unit,
    onSetFixedBaseNow: () -> Unit,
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
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ImageOperationMode.entries.forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = { onModeChange(option) },
                        label = { Text(text = option.label) },
                    )
                }
            }
            if (mode == ImageOperationMode.STRIP_EXIF_ONLY) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Strip ICC color profile",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Off keeps Display P3 / sRGB color accuracy while scrubbing EXIF, XMP, IPTC, thumbnails, comments, and trailing data.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = stripIccProfile,
                        onCheckedChange = onStripIccChange,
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
            if (mode == ImageOperationMode.EDIT_SHIFT) {
                Spacer(modifier = Modifier.height(10.dp))
                if (imageCount == 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExifEditSubMode.entries.forEach { sub ->
                            FilterChip(
                                selected = exifSubMode == sub,
                                onClick = { onExifSubModeChange(sub) },
                                label = { Text(text = sub.label) },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
                if (imageCount == 1 && exifSubMode == ExifEditSubMode.SINGLE_EDIT && exifDraft != null) {
                    ExifEditorSection(
                        draft = exifDraft,
                        dateError = exifDateError,
                        gpsError = exifGpsError,
                        onUpdateDraft = onUpdateExifDraft,
                        onClearGps = onClearExifGps,
                    )
                } else {
                    BatchDateShiftSection(
                        spec = batchShiftSpec,
                        previews = batchShiftPreviews,
                        onUpdateSpec = onUpdateBatchShiftSpec,
                        onSetFixedBaseNow = onSetFixedBaseNow,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExifEditorSection(
    draft: EditableExifSnapshot,
    dateError: String?,
    gpsError: String?,
    onUpdateDraft: ((EditableExifSnapshot) -> EditableExifSnapshot) -> Unit,
    onClearGps: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!draft.isFormatWritable) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "This container format may not support direct EXIF writing. Use JPEG, PNG, or WebP.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
        OutlinedTextField(
            value = draft.dateTimeOriginal,
            onValueChange = { value -> onUpdateDraft { it.copy(dateTimeOriginal = value) } },
            label = { Text(text = "DateTimeOriginal") },
            placeholder = { Text(text = "YYYY:MM:DD HH:MM:SS") },
            isError = dateError != null,
            supportingText = dateError?.let { err -> { Text(text = err) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.make,
                onValueChange = { value -> onUpdateDraft { it.copy(make = value) } },
                label = { Text(text = "Make") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = draft.model,
                onValueChange = { value -> onUpdateDraft { it.copy(model = value) } },
                label = { Text(text = "Model") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.artist,
                onValueChange = { value -> onUpdateDraft { it.copy(artist = value) } },
                label = { Text(text = "Artist") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = draft.software,
                onValueChange = { value -> onUpdateDraft { it.copy(software = value) } },
                label = { Text(text = "Software") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedTextField(
            value = draft.copyright,
            onValueChange = { value -> onUpdateDraft { it.copy(copyright = value) } },
            label = { Text(text = "Copyright") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draft.userComment,
            onValueChange = { value -> onUpdateDraft { it.copy(userComment = value) } },
            label = { Text(text = "User comment") },
            maxLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "Orientation",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ExifOrientationOption.entries.forEach { opt ->
                FilterChip(
                    selected = draft.orientation == opt.exifValue,
                    onClick = { onUpdateDraft { it.copy(orientation = opt.exifValue) } },
                    label = { Text(text = opt.label) },
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "GPS coordinates",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = onClearGps,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(text = "Clear GPS")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft.latitudeText,
                onValueChange = { value -> onUpdateDraft { it.copy(latitudeText = value) } },
                label = { Text(text = "Latitude") },
                placeholder = { Text(text = "-90..90") },
                isError = gpsError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = draft.longitudeText,
                onValueChange = { value -> onUpdateDraft { it.copy(longitudeText = value) } },
                label = { Text(text = "Longitude") },
                placeholder = { Text(text = "-180..180") },
                isError = gpsError != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        if (gpsError != null) {
            Text(
                text = gpsError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
private fun BatchDateShiftSection(
    spec: ExifDateShiftSpec,
    previews: List<ShiftPreviewItem>,
    onUpdateSpec: ((ExifDateShiftSpec) -> ExifDateShiftSpec) -> Unit,
    onSetFixedBaseNow: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BatchDateMode.entries.forEach { mode ->
                FilterChip(
                    selected = spec.mode == mode,
                    onClick = { onUpdateSpec { it.copy(mode = mode) } },
                    label = { Text(text = mode.label) },
                )
            }
        }
        if (spec.mode == BatchDateMode.SIGNED_OFFSET) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = !spec.isNegative,
                    onClick = { onUpdateSpec { it.copy(isNegative = false) } },
                    label = { Text(text = "+ Forward") },
                )
                FilterChip(
                    selected = spec.isNegative,
                    onClick = { onUpdateSpec { it.copy(isNegative = true) } },
                    label = { Text(text = "- Backward") },
                )
                FilterChip(
                    selected = false,
                    onClick = { onUpdateSpec { it.copy(isNegative = true, days = 1, hours = 0, minutes = 0) } },
                    label = { Text(text = "-1d") },
                )
                FilterChip(
                    selected = false,
                    onClick = { onUpdateSpec { it.copy(isNegative = true, days = 0, hours = 1, minutes = 0) } },
                    label = { Text(text = "-1h") },
                )
                FilterChip(
                    selected = false,
                    onClick = { onUpdateSpec { it.copy(isNegative = false, days = 0, hours = 1, minutes = 0) } },
                    label = { Text(text = "+1h") },
                )
                FilterChip(
                    selected = false,
                    onClick = { onUpdateSpec { it.copy(isNegative = false, days = 1, hours = 0, minutes = 0) } },
                    label = { Text(text = "+1d") },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = if (spec.days == 0) "" else spec.days.toString(),
                    onValueChange = { raw ->
                        val parsed = raw.filter(Char::isDigit).toIntOrNull()?.coerceIn(0, 36_500) ?: 0
                        onUpdateSpec { it.copy(days = parsed) }
                    },
                    label = { Text(text = "Days") },
                    placeholder = { Text(text = "0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = if (spec.hours == 0) "" else spec.hours.toString(),
                    onValueChange = { raw ->
                        val parsed = raw.filter(Char::isDigit).toIntOrNull()?.coerceIn(0, 999) ?: 0
                        onUpdateSpec { it.copy(hours = parsed) }
                    },
                    label = { Text(text = "Hours") },
                    placeholder = { Text(text = "0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = if (spec.minutes == 0) "" else spec.minutes.toString(),
                    onValueChange = { raw ->
                        val parsed = raw.filter(Char::isDigit).toIntOrNull()?.coerceIn(0, 999) ?: 0
                        onUpdateSpec { it.copy(minutes = parsed) }
                    },
                    label = { Text(text = "Min") },
                    placeholder = { Text(text = "0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Use file modified time if EXIF date is missing",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = spec.useFileModifiedFallback,
                    onCheckedChange = { checked -> onUpdateSpec { it.copy(useFileModifiedFallback = checked) } },
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = spec.fixedBaseTimestamp,
                    onValueChange = { value -> onUpdateSpec { it.copy(fixedBaseTimestamp = value) } },
                    label = { Text(text = "Fixed date/time") },
                    placeholder = { Text(text = "YYYY:MM:DD HH:MM:SS") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = onSetFixedBaseNow) {
                    Text(text = "Now")
                }
            }
        }
        if (previews.isNotEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Preview (${previews.size} photo(s))",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    previews.forEach { preview ->
                        Column {
                            Text(
                                text = preview.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val line = if (preview.afterTimestamp != null) {
                                val before = preview.beforeTimestamp ?: "None"
                                val suffix = if (preview.usedFallback) " (file time)" else ""
                                "$before -> ${preview.afterTimestamp}$suffix"
                            } else {
                                preview.warning ?: "Unavailable"
                            }
                            Text(
                                text = line,
                                style = LocalKerfTypography.current.monoPath,
                                color = if (preview.afterTimestamp != null) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                            )
                        }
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
    targetSizePreset: VideoTargetSizePreset,
    muteVideo: Boolean,
    singleVideoDurationMs: Long,
    trimStartMs: Long,
    trimEndMs: Long,
    toneMapHdrToSdr: Boolean,
    onPresetChange: (VideoAudioPreset) -> Unit,
    onResolutionChange: (VideoResolutionCap) -> Unit,
    onTargetSizeChange: (VideoTargetSizePreset) -> Unit,
    onMuteVideoChange: (Boolean) -> Unit,
    onTrimRangeChange: (Long, Long) -> Unit,
    onResetTrim: () -> Unit,
    onToneMapHdrChange: (Boolean) -> Unit,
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
                    text = "Target size (approx.)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VideoTargetSizePreset.entries.forEach { sizeOption ->
                        FilterChip(
                            selected = targetSizePreset == sizeOption,
                            onClick = { onTargetSizeChange(sizeOption) },
                            label = { Text(text = sizeOption.label) },
                        )
                    }
                }
                if (targetSizePreset != VideoTargetSizePreset.AUTO) {
                    Text(
                        text = "Hardware encoders target an approximate file size; retry smaller if an OEM encoder overshoots.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Mute audio",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Strip the audio track when exporting video.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = muteVideo,
                        onCheckedChange = onMuteVideoChange,
                    )
                }
                if (singleVideoDurationMs > 1_000L) {
                    val normalized = VideoTrimValidator.normalize(
                        startMs = trimStartMs,
                        endMs = if (trimEndMs > 0L) trimEndMs else singleVideoDurationMs,
                        durationMs = singleVideoDurationMs,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Trim clip: ${VideoTrimValidator.formatDurationMs(normalized.startMs)} – ${VideoTrimValidator.formatDurationMs(normalized.endMs)} (${VideoTrimValidator.formatDurationMs(normalized.durationMs)})",
                            style = LocalKerfTypography.current.monoMetric,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (normalized.isTrimmed) {
                            TextButton(onClick = onResetTrim) {
                                Text(text = "Reset")
                            }
                        }
                    }
                    androidx.compose.runtime.key(singleVideoDurationMs) {
                        val rangeSliderState = androidx.compose.material3.rememberRangeSliderState(
                            startValue = normalized.startMs.toFloat(),
                            endValue = normalized.endMs.toFloat(),
                            steps = 0,
                            trackRange = 0f..singleVideoDurationMs.toFloat(),
                        )
                        LaunchedEffect(normalized.startMs, normalized.endMs) {
                            val targetStart = normalized.startMs.toFloat()
                            val targetEnd = normalized.endMs.toFloat()
                            if (rangeSliderState.startValue != targetStart) {
                                rangeSliderState.startValue = targetStart
                            }
                            if (rangeSliderState.endValue != targetEnd) {
                                rangeSliderState.endValue = targetEnd
                            }
                        }
                        RangeSlider(
                            state = rangeSliderState,
                            onValueChange = { range ->
                                rangeSliderState.startValue = range.start
                                rangeSliderState.endValue = range.endInclusive
                                onTrimRangeChange(range.start.toLong(), range.endInclusive.toLong())
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Tone-map HDR to SDR",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Prevents washed-out colors on older players when converting HDR phone videos.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = toneMapHdrToSdr,
                        onCheckedChange = onToneMapHdrChange,
                    )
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
                    val summary = item.exifSummary
                    val tagCount = summary?.sensitiveTagCount ?: 0
                    if (tagCount > 0) {
                        append(" · $tagCount EXIF tag(s)")
                    } else if (summary?.hasAnyPrivacyMetadata == true && summary.metadataBytes > 0L) {
                        append(" · ${ByteFormatter.formatDecimal(summary.metadataBytes)} metadata")
                    }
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
    onShareCleaned: () -> Unit,
    onOpenFolder: () -> Unit,
    onRetrySmaller: () -> Unit,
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
            if (summary.canRetrySmaller) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onRetrySmaller,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Retry smaller")
                }
                Text(
                    text = "Output exceeded target size; retry uses a lower bitrate margin.",
                    style = MaterialTheme.typography.bodySmall,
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
            if (summary.outputUrisOrPaths.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = onShareCleaned,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = if (summary.isExifEdit) "Share output" else "Share cleaned")
                    }
                    OutlinedButton(
                        onClick = onOpenFolder,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_folder),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Open folder")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = onDone,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(text = "Done")
                }
            } else {
                Button(
                    onClick = onDone,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Done")
                }
            }
        }
    }
}

private fun shareCleanedOutputs(context: Context, paths: List<String>) {
    val chooser = MediaShareHelper.buildShareChooserIntent(context, paths) ?: return
    try {
        context.startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No app available to share files", Toast.LENGTH_SHORT).show()
    }
}

private fun openOutputFolder(context: Context, paths: List<String>) {
    if (paths.firstOrNull()?.startsWith("content://") == true) {
        Toast.makeText(context, "Saved in original SD card / SAF location", Toast.LENGTH_LONG).show()
        return
    }
    val intent = MediaShareHelper.buildOpenFolderIntent(paths)
    if (intent == null) {
        Toast.makeText(context, "Output folder unavailable", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        val folderPath = paths.firstOrNull()?.let { File(it).parent } ?: "Kerf output folder"
        Toast.makeText(context, "Saved in $folderPath", Toast.LENGTH_LONG).show()
    }
}
