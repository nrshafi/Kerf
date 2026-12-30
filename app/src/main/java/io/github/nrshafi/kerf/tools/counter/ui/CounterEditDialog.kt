package io.github.nrshafi.kerf.tools.counter.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.tools.counter.domain.AutoResetPeriod
import io.github.nrshafi.kerf.tools.counter.domain.CounterEngine

@Composable
fun CounterEditDialog(
    draft: CounterEditDraft,
    onUpdate: ((CounterEditDraft) -> CounterEditDraft) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = if (draft.id == null) "New counter" else "Edit counter")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = { v -> onUpdate { it.copy(name = v) } },
                    label = { Text(text = "Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.valueText,
                        onValueChange = { v -> onUpdate { it.copy(valueText = v) } },
                        label = { Text(text = "Value") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.defaultValueText,
                        onValueChange = { v -> onUpdate { it.copy(defaultValueText = v) } },
                        label = { Text(text = "Reset to") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.stepText,
                        onValueChange = { v -> onUpdate { it.copy(stepText = v) } },
                        label = { Text(text = "Step") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.quickStepsText,
                        onValueChange = { v -> onUpdate { it.copy(quickStepsText = v) } },
                        label = { Text(text = "Quick chips") },
                        placeholder = { Text(text = "1, 5, 10, 33") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.minValueText,
                        onValueChange = { v -> onUpdate { it.copy(minValueText = v) } },
                        label = { Text(text = "Min (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.maxValueText,
                        onValueChange = { v -> onUpdate { it.copy(maxValueText = v) } },
                        label = { Text(text = "Max (optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft.goalValueText,
                        onValueChange = { v -> onUpdate { it.copy(goalValueText = v) } },
                        label = { Text(text = "Goal") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.milestoneEveryText,
                        onValueChange = { v -> onUpdate { it.copy(milestoneEveryText = v) } },
                        label = { Text(text = "Milestone every") },
                        placeholder = { Text(text = "e.g. 33") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = draft.tag,
                    onValueChange = { v -> onUpdate { it.copy(tag = v) } },
                    label = { Text(text = "Tag / group") },
                    placeholder = { Text(text = "e.g. Habits, Daily") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Color accent",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (idx in 0 until CounterEngine.COLOR_TOKEN_COUNT) {
                        val accent = counterAccentFor(idx)
                        val selected = draft.colorTokenIndex == idx
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(accent.container)
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                                            CircleShape,
                                        )
                                    } else {
                                        Modifier.border(
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            CircleShape,
                                        )
                                    },
                                )
                                .clickable { onUpdate { it.copy(colorTokenIndex = idx) } },
                        ) {
                            if (selected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = "Selected accent",
                                    tint = accent.content,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "Auto-reset (lazy on app open)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AutoResetPeriod.entries.forEach { period ->
                        FilterChip(
                            selected = draft.autoReset == period,
                            onClick = { onUpdate { it.copy(autoReset = period) } },
                            label = { Text(text = period.label) },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(text = "Lock value", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = draft.locked,
                        onCheckedChange = { checked -> onUpdate { it.copy(locked = checked) } },
                    )
                }
                if (onDelete != null && draft.id != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    TextButton(onClick = onDelete) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Delete counter", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onSave) {
                Text(text = "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}
