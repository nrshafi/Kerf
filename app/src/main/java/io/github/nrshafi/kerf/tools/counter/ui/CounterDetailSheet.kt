package io.github.nrshafi.kerf.tools.counter.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.tools.counter.domain.CounterEventType
import io.github.nrshafi.kerf.tools.counter.domain.CounterItem
import io.github.nrshafi.kerf.tools.counter.domain.CounterStats
import io.github.nrshafi.kerf.tools.counter.domain.DailyBucket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CounterDetailSheet(
    item: CounterItem,
    stats: CounterStats,
    show30Days: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onToggleChartRange: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onReset: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onDismiss: () -> Unit,
) {
    val mono = LocalKerfTypography.current.monoMetric
    val monoPath = LocalKerfTypography.current.monoPath
    val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm:ss", Locale.US) }
    val buckets = if (show30Days) stats.buckets30Days else stats.buckets7Days

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Value ${item.value} • Step ${item.step}" +
                                (item.goalValue?.let { " • Goal $it" }.orEmpty()) +
                                (if (item.tag.isNotBlank()) " • ${item.tag}" else ""),
                            style = monoPath,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(onClick = onEdit) {
                        Text(text = "Edit")
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.weight(1f)) {
                        Icon(painter = painterResource(R.drawable.ic_undo), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Undo")
                    }
                    OutlinedButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.weight(1f)) {
                        Icon(painter = painterResource(R.drawable.ic_redo), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Redo")
                    }
                    OutlinedButton(onClick = onReset, modifier = Modifier.weight(1f)) {
                        Icon(painter = painterResource(R.drawable.ic_refresh), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Reset")
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatMiniCard(label = "Today", value = signed(stats.todayDelta), modifier = Modifier.weight(1f))
                    StatMiniCard(label = "Yesterday", value = signed(stats.yesterdayDelta), modifier = Modifier.weight(1f))
                    StatMiniCard(label = "Streak", value = "${stats.currentDailyStreak}d", modifier = Modifier.weight(1f))
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatMiniCard(label = "7 days", value = signed(stats.last7DaysDelta), modifier = Modifier.weight(1f))
                    StatMiniCard(label = "30 days", value = signed(stats.last30DaysDelta), modifier = Modifier.weight(1f))
                    StatMiniCard(label = "Min / Max", value = "${stats.allTimeMin}/${stats.allTimeMax}", modifier = Modifier.weight(1f))
                }
            }

            item {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (show30Days) "Last 30 days activity" else "Last 7 days activity",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilterChip(
                                    selected = !show30Days,
                                    onClick = { onToggleChartRange(false) },
                                    label = { Text(text = "7d") },
                                )
                                FilterChip(
                                    selected = show30Days,
                                    onClick = { onToggleChartRange(true) },
                                    label = { Text(text = "30d") },
                                )
                            }
                        }
                        DailyActivityBarChart(
                            buckets = buckets,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(110.dp),
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Recent history (${item.events.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(onClick = onDuplicate) {
                        Text(text = "Duplicate")
                    }
                }
            }

            if (item.events.isEmpty()) {
                item {
                    Text(
                        text = "No events recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 24.dp),
                    )
                }
            } else {
                items(item.events.asReversed().take(100)) { event ->
                    val label = when (event.type) {
                        CounterEventType.INCREMENT -> "Add"
                        CounterEventType.DECREMENT -> "Subtract"
                        CounterEventType.SET -> "Set"
                        CounterEventType.RESET -> "Reset"
                        CounterEventType.AUTO_RESET -> "Auto-reset"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(text = label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = timeFmt.format(Date(event.timestampMillis)),
                                style = monoPath,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "${signed(event.delta)} → ${event.resultingValue}",
                            style = mono,
                            color = if (event.delta >= 0L) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun StatMiniCard(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = LocalKerfTypography.current.monoMetric,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun DailyActivityBarChart(
    buckets: List<DailyBucket>,
    modifier: Modifier = Modifier,
) {
    val positiveColor = MaterialTheme.colorScheme.primary
    val negativeColor = MaterialTheme.colorScheme.error
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Canvas(modifier = modifier) {
        if (buckets.isEmpty()) return@Canvas
        val maxAbs = buckets.maxOf { abs(it.netDelta) }.coerceAtLeast(1L).toFloat()
        val gap = if (buckets.size > 14) 3.dp.toPx() else 8.dp.toPx()
        val barWidth = ((size.width - gap * (buckets.size - 1)) / buckets.size).coerceAtLeast(2f)
        val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

        buckets.forEachIndexed { idx, bucket ->
            val x = idx * (barWidth + gap)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = radius,
            )
            if (bucket.netDelta != 0L) {
                val fraction = (abs(bucket.netDelta).toFloat() / maxAbs).coerceIn(0.08f, 1f)
                val barHeight = size.height * fraction
                drawRoundRect(
                    color = if (bucket.netDelta > 0L) positiveColor else negativeColor,
                    topLeft = Offset(x, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = radius,
                )
            }
        }
    }
}

private fun signed(delta: Long): String = if (delta > 0L) "+$delta" else delta.toString()
