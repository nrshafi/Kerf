package io.github.nrshafi.kerf.tools.regexlab

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.MetricChip

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegexLabScreen(
    state: RegexLabUiState,
    onBack: () -> Unit,
    onPatternChange: (String) -> Unit,
    onSampleTextChange: (String) -> Unit,
    onReplacementChange: (String) -> Unit,
    onToggleShowReplace: () -> Unit,
    onToggleIgnoreCase: () -> Unit,
    onToggleMultiline: () -> Unit,
    onToggleDotAll: () -> Unit,
    onApplyPreset: (RegexPreset) -> Unit,
    onShowMessage: (String) -> Unit,
    onStatusMessageShown: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val eval = remember(state.pattern, state.sampleText, state.flags, state.showReplace, state.replacement) {
        state.result
    }

    LaunchedEffect(state.statusMessage) {
        if (!state.statusMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(state.statusMessage)
            onStatusMessageShown()
        }
    }

    val primaryHighlight = MaterialTheme.colorScheme.primaryContainer
    val onPrimaryHighlight = MaterialTheme.colorScheme.onPrimaryContainer
    val altHighlight = MaterialTheme.colorScheme.tertiaryContainer
    val onAltHighlight = MaterialTheme.colorScheme.onTertiaryContainer

    val highlightedSample = remember(state.sampleText, eval.matches, primaryHighlight, altHighlight) {
        buildAnnotatedString {
            append(state.sampleText)
            eval.matches.forEachIndexed { idx, match ->
                if (match.start in 0..state.sampleText.length &&
                    match.end in match.start..state.sampleText.length &&
                    match.end > match.start
                ) {
                    val bg = if (idx % 2 == 0) primaryHighlight else altHighlight
                    val fg = if (idx % 2 == 0) onPrimaryHighlight else onAltHighlight
                    addStyle(SpanStyle(background = bg, color = fg), match.start, match.end)
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_regex_lab_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = onToggleShowReplace) {
                        Text(if (state.showReplace) "Hide replace" else "Replace")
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RegexLabEngine.PRESETS.forEach { preset ->
                        FilterChip(
                            selected = state.pattern == preset.pattern,
                            onClick = { onApplyPreset(preset) },
                            label = { Text(preset.label) },
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = state.pattern,
                    onValueChange = onPatternChange,
                    modifier = Modifier.fillMaxWidth(),
                    isError = !eval.isValid,
                    singleLine = true,
                    label = { Text("Regex pattern") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    supportingText = if (!eval.isValid) {
                        {
                            val pos = eval.errorIndex?.let { " at index $it" }.orEmpty()
                            Text("${eval.errorMessage}$pos")
                        }
                    } else {
                        null
                    },
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.flags.ignoreCase,
                        onClick = onToggleIgnoreCase,
                        label = { Text("i (case)") },
                    )
                    FilterChip(
                        selected = state.flags.multiline,
                        onClick = onToggleMultiline,
                        label = { Text("m (lines)") },
                    )
                    FilterChip(
                        selected = state.flags.dotMatchesAll,
                        onClick = onToggleDotAll,
                        label = { Text("s (dotall)") },
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = state.sampleText,
                    onValueChange = onSampleTextChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp, max = 180.dp),
                    label = { Text("Test text") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
            }

            if (state.showReplace) {
                item {
                    OutlinedTextField(
                        value = state.replacement,
                        onValueChange = onReplacementChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = !eval.replaceError.isNullOrBlank(),
                        label = { Text("Replacement (supports \$1, \$2)") },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        supportingText = eval.replaceError?.let { err -> { Text(err) } },
                    )
                }
                val replaced = eval.replacedPreview
                if (replaced != null) {
                    item {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.outlinedCardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Replace preview", style = MaterialTheme.typography.labelLarge)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = replaced,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                OutlinedButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("Kerf regex replace", replaced))
                                        onShowMessage("Replaced text copied")
                                    },
                                ) {
                                    Text("Copy replaced")
                                }
                            }
                        }
                    }
                }
            }

            if (!eval.isValid) {
                item {
                    KerfErrorCard(
                        title = "Syntax error",
                        message = eval.errorMessage ?: "Invalid regular expression",
                    )
                }
            } else {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricChip(text = "${eval.matches.size} match${if (eval.matches.size == 1) "" else "es"}")
                        if (eval.truncatedAtLimit) {
                            MetricChip(text = "Capped at 500")
                        }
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
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Highlighted preview", style = MaterialTheme.typography.labelLarge)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = highlightedSample,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }

                items(eval.matches.take(100), key = { "${it.matchIndex}_${it.start}" }) { match ->
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MetricChip(text = "#${match.matchIndex}")
                                MetricChip(text = "[${match.start}..${match.end})")
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = match.value.ifEmpty { "(empty match)" },
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            )
                            if (match.groups.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                match.groups.forEach { group ->
                                    Text(
                                        text = "  \$${group.groupIndex}: ${group.value ?: "(unmatched)"}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
