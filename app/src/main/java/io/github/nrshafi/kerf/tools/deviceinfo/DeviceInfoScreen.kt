package io.github.nrshafi.kerf.tools.deviceinfo

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfLoadingState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DeviceInfoScreen(
    state: DeviceInfoUiState,
    onBack: () -> Unit,
    onResume: () -> Unit,
    onPause: () -> Unit,
    onBatteryChanged: (Intent?) -> Unit,
    onSelectSection: (DeviceInfoSection) -> Unit,
    onToggleSensorMonitor: () -> Unit,
    onSensorReading: (Int, FloatArray) -> Unit,
    onRefresh: () -> Unit,
    onShowMessage: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var isResumed by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onStatusMessageShown()
    }

    DisposableEffect(lifecycleOwner, context) {
        var batteryReceiver: BroadcastReceiver? = null
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isResumed = true
                    onResume()
                    if (batteryReceiver == null) {
                        val receiver = object : BroadcastReceiver() {
                            override fun onReceive(c: Context?, intent: Intent?) {
                                onBatteryChanged(intent)
                            }
                        }
                        val sticky = ContextCompat.registerReceiver(
                            context,
                            receiver,
                            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                            ContextCompat.RECEIVER_NOT_EXPORTED,
                        )
                        onBatteryChanged(sticky)
                        batteryReceiver = receiver
                    }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isResumed = false
                    onPause()
                    batteryReceiver?.let {
                        try {
                            context.unregisterReceiver(it)
                        } catch (_: IllegalArgumentException) {
                            // Receiver already unregistered.
                        }
                    }
                    batteryReceiver = null
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            isResumed = false
            onPause()
            batteryReceiver?.let {
                try {
                    context.unregisterReceiver(it)
                } catch (_: IllegalArgumentException) {
                    // Receiver already unregistered.
                }
            }
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(isResumed, state.sensorMonitorExpanded, context) {
        if (!isResumed || !state.sensorMonitorExpanded) {
            return@DisposableEffect onDispose {}
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return@DisposableEffect onDispose {}
        val lastEmitMs = HashMap<Int, Long>()
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (event == null) return
                val type = event.sensor.type
                val now = android.os.SystemClock.elapsedRealtime()
                val prev = lastEmitMs[type] ?: 0L
                if (now - prev >= 100L) {
                    lastEmitMs[type] = now
                    onSensorReading(type, event.values.copyOf())
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        for (sensorType in DeviceInfoCollector.MONITORED_SENSOR_TYPES) {
            val sensor = sensorManager.getDefaultSensor(sensorType) ?: continue
            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_device_info_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !state.isLoading,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "Refresh hardware info",
                        )
                    }
                    IconButton(
                        enabled = state.snapshot != null,
                        onClick = {
                            val snap = state.snapshot ?: return@IconButton
                            val report = DeviceInfoFormatter.formatPlainTextReport(snap, state.battery)
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Kerf hardware report", report))
                            onShowMessage("Hardware report copied")
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = "Copy spec report",
                        )
                    }
                    IconButton(
                        enabled = state.snapshot != null,
                        onClick = {
                            val snap = state.snapshot ?: return@IconButton
                            val report = DeviceInfoFormatter.formatPlainTextReport(snap, state.battery)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "${snap.os.manufacturer} ${snap.os.model} specs")
                                putExtra(Intent.EXTRA_TEXT, report)
                            }
                            try {
                                context.startActivity(Intent.createChooser(intent, "Share hardware report"))
                            } catch (_: Exception) {
                                Toast.makeText(context, "No app found to share report", Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_share),
                            contentDescription = "Share spec report",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { contentPadding ->
        val snap = state.snapshot
        if (state.isLoading || snap == null) {
            KerfLoadingState(
                label = "Reading hardware & codecs...",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
            )
        } else {
            val section = state.selectedSection
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DeviceInfoSection.entries.forEach { tab ->
                            FilterChip(
                                selected = section == tab,
                                onClick = { onSelectSection(tab) },
                                label = { Text(text = tab.label) },
                            )
                        }
                    }
                }

                if (section == DeviceInfoSection.ALL || section == DeviceInfoSection.SOC) {
                    item {
                        InfoSectionCard(title = "Device & OS") {
                            MetricRow("Model", "${snap.os.manufacturer} ${snap.os.model}".trim())
                            MetricRow("Device", snap.os.device)
                            MetricRow("Android", "${snap.os.androidRelease} (API ${snap.os.sdkInt})")
                            if (snap.os.securityPatch.isNotBlank()) {
                                MetricRow("Security patch", snap.os.securityPatch)
                            }
                            MetricRow("Kernel", snap.os.kernelVersion)
                        }
                    }
                    item {
                        InfoSectionCard(title = "SoC & CPU") {
                            MetricRow("SoC", "${snap.soc.socManufacturer} ${snap.soc.socModel}".trim())
                            MetricRow("Hardware / Board", "${snap.soc.hardware} / ${snap.soc.board}")
                            MetricRow("Architecture", snap.soc.arch)
                            MetricRow("Cores", snap.soc.coreCount.toString())
                            MetricRow("ABIs", snap.soc.supportedAbis.joinToString(", "))
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            if (snap.soc.sysfsRestricted) {
                                Text(
                                    text = "Per-core clock frequencies are restricted by SELinux/sysfs on this device.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                snap.soc.cores.forEach { core ->
                                    MetricRow(
                                        label = "CPU ${core.coreIndex}",
                                        value = "${DeviceInfoFormatter.formatFreqKhz(core.curKhz)}  (${DeviceInfoFormatter.formatFreqKhz(core.minKhz)}–${DeviceInfoFormatter.formatFreqKhz(core.maxKhz)})",
                                    )
                                }
                            }
                        }
                    }
                }

                if (section == DeviceInfoSection.ALL || section == DeviceInfoSection.MEMORY) {
                    item {
                        val ramFrac = if (snap.memory.totalRamBytes > 0L) {
                            (snap.memory.usedRamBytes.toFloat() / snap.memory.totalRamBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val storFrac = if (snap.memory.internalTotalBytes > 0L) {
                            (snap.memory.internalUsedBytes.toFloat() / snap.memory.internalTotalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        InfoSectionCard(title = "Memory & storage") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(text = "RAM", style = MaterialTheme.typography.titleSmall)
                                if (snap.memory.lowMemory) {
                                    MetricChip(
                                        text = "Low memory",
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { ramFrac },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            MetricRow("Used / Total", "${ByteFormatter.formatDecimal(snap.memory.usedRamBytes)} / ${ByteFormatter.formatDecimal(snap.memory.totalRamBytes)}")
                            MetricRow("Available", ByteFormatter.formatDecimal(snap.memory.availRamBytes))
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            Text(text = "Internal storage", style = MaterialTheme.typography.titleSmall)
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { storFrac },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            MetricRow("Used / Total", "${ByteFormatter.formatDecimal(snap.memory.internalUsedBytes)} / ${ByteFormatter.formatDecimal(snap.memory.internalTotalBytes)}")
                            MetricRow("Free", ByteFormatter.formatDecimal(snap.memory.internalFreeBytes))
                        }
                    }
                }

                if (section == DeviceInfoSection.ALL || section == DeviceInfoSection.BATTERY) {
                    item {
                        val b = state.battery
                        InfoSectionCard(title = "Battery (live)") {
                            MetricRow("Level", if (b.levelPercent >= 0) "${b.levelPercent}%" else "N/A")
                            MetricRow("Status / Source", "${b.statusLabel} · ${b.sourceLabel}")
                            MetricRow("Health / Tech", "${b.healthLabel} · ${b.technology}")
                            MetricRow("Temperature", DeviceInfoFormatter.formatBatteryTempTenths(b.temperatureTenthsC))
                            MetricRow("Voltage", if (b.voltageMv > 0) "${b.voltageMv} mV" else "N/A")
                            MetricRow("Current", DeviceInfoFormatter.formatBatteryCurrentMicroAmps(b.currentNowMicroAmps))
                            MetricRow("Charge counter", DeviceInfoFormatter.formatChargeCounterMicroAh(b.chargeCounterMicroAh))
                        }
                    }
                }

                if (section == DeviceInfoSection.ALL || section == DeviceInfoSection.DISPLAY) {
                    item {
                        val d = snap.display
                        InfoSectionCard(title = "Display") {
                            MetricRow("Resolution", "${d.widthPx} × ${d.heightPx} px")
                            MetricRow("Logical size", "${d.widthDp} × ${d.heightDp} dp")
                            MetricRow("Density", "${d.densityDpi} dpi")
                            MetricRow("Active refresh", DeviceInfoFormatter.formatRefreshRateHz(d.activeRefreshHz))
                            MetricRow("Supported rates", d.supportedRefreshRatesHz.joinToString(", ") { DeviceInfoFormatter.formatRefreshRateHz(it) })
                            MetricRow("Wide color gamut", if (d.isWideColorGamut) "Supported" else "Standard")
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "HDR formats",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (d.hdrTypes.isEmpty()) {
                                    MetricChip(text = "None reported")
                                } else {
                                    d.hdrTypes.forEach { hdr ->
                                        MetricChip(
                                            text = hdr,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (section == DeviceInfoSection.ALL || section == DeviceInfoSection.CODECS) {
                    item {
                        val semantic = LocalKerfColors.current
                        InfoSectionCard(title = "Media codecs") {
                            snap.codecs.forEachIndexed { idx, codec ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = codec.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = codec.mimeType,
                                            style = LocalKerfTypography.current.monoPath,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        val decLabel = DeviceInfoFormatter.formatCodecSummaryLabel(codec.hasHwDecoder, codec.hasSwDecoder)
                                        val encLabel = DeviceInfoFormatter.formatCodecSummaryLabel(codec.hasHwEncoder, codec.hasSwEncoder)
                                        MetricChip(
                                            text = "Dec: $decLabel",
                                            containerColor = if (codec.hasHwDecoder) semantic.savingsContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = if (codec.hasHwDecoder) semantic.savings else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        MetricChip(
                                            text = "Enc: $encLabel",
                                            containerColor = if (codec.hasHwEncoder) semantic.savingsContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = if (codec.hasHwEncoder) semantic.savings else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (section == DeviceInfoSection.ALL || section == DeviceInfoSection.SENSORS) {
                    item {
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
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(onClick = onToggleSensorMonitor),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Live sensor monitor",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = if (state.sensorMonitorExpanded) {
                                                "Streaming accelerometer, gyro, mag, light, proximity, barometer"
                                            } else {
                                                "Tap to start live readings (pauses automatically when leaving)"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        painter = painterResource(
                                            if (state.sensorMonitorExpanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down,
                                        ),
                                        contentDescription = if (state.sensorMonitorExpanded) "Collapse monitor" else "Expand monitor",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                if (state.sensorMonitorExpanded) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    if (state.liveSensorReadings.isEmpty()) {
                                        Text(
                                            text = "Waiting for sensor events...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
                                        state.liveSensorReadings.values.sortedBy { it.label }.forEach { reading ->
                                            MetricRow(
                                                label = reading.label,
                                                value = if (reading.unit.isNotBlank()) "${reading.formattedValue} ${reading.unit}" else reading.formattedValue,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text(
                            text = "All hardware sensors (${snap.sensors.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    items(
                        items = snap.sensors,
                        key = { "${it.type}_${it.name}_${it.vendor}" },
                    ) { sensor ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sensor.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${sensor.typeLabel} · ${sensor.vendor}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${String.format(Locale.US, "%.2f", sensor.powerMa)} mA",
                                    style = LocalKerfTypography.current.monoMetric,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun InfoSectionCard(
    title: String,
    content: @Composable () -> Unit,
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
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = LocalKerfTypography.current.monoMetric,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
