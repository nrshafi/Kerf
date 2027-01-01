package io.github.nrshafi.kerf.tools.urlclean

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Button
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfEmptyState
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UrlCleanerScreen(
    state: UrlCleanerUiState,
    onBack: () -> Unit,
    onInputChanged: (String) -> Unit,
    onClearInput: () -> Unit,
    onShareLinkOnlyChange: (Boolean) -> Unit,
    onStripAllParamsChange: (Boolean) -> Unit = {},
    onToggleManualRemoveKey: (String) -> Unit = {},
    onResetManualRemovals: () -> Unit = {},
    onShowMessage: (String) -> Unit,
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

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_url_cleaner_title)) },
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
    ) { contentPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                        Text(
                            text = "Paste link or shared message",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = state.rawInput,
                            onValueChange = onInputChanged,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(text = "https://x.com/... or https://instagram.com/...") },
                            minLines = 2,
                            maxLines = 5,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            TextButton(
                                onClick = {
                                    val pasted = readClipboardText(context)
                                    if (!pasted.isNullOrBlank()) {
                                        onInputChanged(pasted)
                                    } else {
                                        onShowMessage("Clipboard is empty")
                                    }
                                },
                            ) {
                                Text(text = "Paste")
                            }
                            if (state.rawInput.isNotEmpty()) {
                                TextButton(onClick = onClearInput) {
                                    Text(text = "Clear")
                                }
                            }
                        }
                    }
                }
            }

            if (state.rawInput.isBlank()) {
                item {
                    KerfEmptyState(
                        title = "Clean tracking links offline",
                        description = "Share any link to Kerf from X, Instagram, Threads, YouTube, TikTok, Reddit, or your browser. Uses path allowlists to catch rotating share tokens (like X's EC=/WB=/a= and Instagram's srtk/stkn/igsi/igsh), strips utm_*/fbclid/gclid, and unwraps redirect wrappers offline.",
                        iconRes = R.drawable.ic_link_clean,
                    )
                }
            } else if (state.result.entries.isEmpty()) {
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
                            Text(
                                text = "No http/https link detected",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Only http:// and https:// URLs (or bare social/www links) are inspected and cleaned. Other schemes stay untouched.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                item {
                    val result = state.result
                    val unwrappedCount = result.entries.count { it.unwrappedFrom != null }
                    val ruleLabels = result.entries.mapNotNull { it.matchedRuleLabel }.distinct()
                    val statusText = when {
                        result.totalRemovedParams > 0 && unwrappedCount > 0 ->
                            "Unwrapped $unwrappedCount redirect(s) · removed ${result.totalRemovedParams} tracker(s)"
                        result.totalRemovedParams > 0 ->
                            "Removed ${result.totalRemovedParams} tracking parameter(s)"
                        unwrappedCount > 0 ->
                            "Unwrapped $unwrappedCount redirect link(s)"
                        result.anyChanged ->
                            "Cleaned tracking suffix"
                        else ->
                            "Link is already clean"
                    }
                    val outputText = state.effectiveOutputText()

                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MetricChip(
                                    text = statusText,
                                    containerColor = if (result.anyChanged) semantic.savingsContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = if (result.anyChanged) semantic.savings else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                ruleLabels.forEach { label ->
                                    MetricChip(text = label)
                                }
                                if (result.entries.size > 1) {
                                    MetricChip(text = "${result.entries.size} links")
                                }
                            }
                            if (result.hasSurroundingText || result.totalKeptParams > 0 || state.stripAllParams) {
                                Spacer(modifier = Modifier.height(10.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (result.hasSurroundingText) {
                                        FilterChip(
                                            selected = state.shareLinkOnly,
                                            onClick = { onShareLinkOnlyChange(true) },
                                            label = { Text(text = "Link only") },
                                        )
                                        FilterChip(
                                            selected = !state.shareLinkOnly,
                                            onClick = { onShareLinkOnlyChange(false) },
                                            label = { Text(text = "Keep text") },
                                        )
                                    }
                                    if (result.totalKeptParams > 0 || state.stripAllParams) {
                                        FilterChip(
                                            selected = state.stripAllParams,
                                            onClick = { onStripAllParamsChange(!state.stripAllParams) },
                                            label = { Text(text = "Strip all params") },
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = outputText,
                                style = LocalKerfTypography.current.monoPath,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 8,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Button(
                                    onClick = {
                                        copyToClipboard(context, outputText)
                                        onShowMessage("Clean link copied")
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_copy),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Copy clean")
                                }
                                OutlinedButton(
                                    onClick = { sharePlainText(context, outputText, onShowMessage) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_share),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Share clean")
                                }
                            }
                        }
                    }
                }

                if (state.result.anyOpaqueShortener) {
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
                                Text(
                                    text = "Shortened link cannot be expanded offline",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Redirect shorteners like t.co, bit.ly, amzn.to, and vm.tiktok.com only reveal their target URL on their servers. Kerf stays 100% offline, so open the link in your browser first and share the resolved URL here to strip trackers.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (state.result.anyChanged) {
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
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Removed items",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (state.manualRemoveKeys.isNotEmpty() || state.stripAllParams) {
                                        TextButton(onClick = onResetManualRemovals) {
                                            Text(text = "Reset")
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    state.result.entries.forEach { entry ->
                                        entry.unwrappedFrom?.let { host ->
                                            MetricChip(text = "Unwrapped: $host")
                                        }
                                        entry.strippedPathSuffix?.let { suffix ->
                                            MetricChip(text = "Path: $suffix")
                                        }
                                        entry.strippedFragment?.let { fragment ->
                                            MetricChip(text = "Fragment: $fragment")
                                        }
                                        entry.removedParams.forEach { param ->
                                            MetricChip(text = "${param.key} · ${param.reason}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val keptParams = state.result.entries
                    .flatMap { it.keptParams }
                    .distinctBy { it.key.lowercase() }
                if (keptParams.isNotEmpty()) {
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
                                Text(
                                    text = "Kept parameters (tap to remove)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    keptParams.forEach { param ->
                                        val label = if (param.valuePreview.isNotEmpty()) {
                                            "${param.key}=${param.valuePreview.take(16)}"
                                        } else {
                                            param.key
                                        }
                                        FilterChip(
                                            selected = false,
                                            onClick = { onToggleManualRemoveKey(param.key) },
                                            label = {
                                                Text(
                                                    text = label,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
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
}

private fun readClipboardText(context: Context): String? {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cm.primaryClip ?: return null
    if (clip.itemCount <= 0) return null
    return clip.getItemAt(0).coerceToText(context)?.toString()
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("Clean URL", text))
}

private fun sharePlainText(context: Context, text: String, onError: (String) -> Unit) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share clean link"))
    } catch (_: ActivityNotFoundException) {
        onError("No app available to share text")
    }
}
