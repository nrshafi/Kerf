package io.github.nrshafi.kerf.tools.codec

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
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
import androidx.compose.ui.unit.dp
import io.github.nrshafi.kerf.R
import io.github.nrshafi.kerf.core.designsystem.KerfErrorCard
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors
import io.github.nrshafi.kerf.core.designsystem.LocalKerfTypography
import io.github.nrshafi.kerf.core.designsystem.MetricChip
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodecScreen(
    state: CodecUiState,
    onBack: () -> Unit,
    onTabChange: (CodecTab) -> Unit,
    onInputChange: (String) -> Unit,
    onToggleDecode: () -> Unit,
    onToggleBase64UrlSafe: () -> Unit,
    onToggleBase64NoPadding: () -> Unit,
    onToggleUrlPlus: () -> Unit,
    onToggleHexSpaced: () -> Unit,
    onSwap: () -> Unit,
    onClear: () -> Unit,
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

    val copyText: (String, String) -> Unit = { label, value ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        onShowMessage("Copied $label")
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.tool_codec_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
        ) {
            PrimaryTabRow(
                selectedTabIndex = state.activeTab.ordinal,
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                CodecTab.entries.forEach { tab ->
                    Tab(
                        selected = state.activeTab == tab,
                        onClick = { onTabChange(tab) },
                        text = { Text(text = tab.label) },
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (state.activeTab != CodecTab.JWT) {
                            FilterChip(
                                selected = !state.isDecodeMode,
                                onClick = { if (state.isDecodeMode) onToggleDecode() },
                                label = { Text(text = "Encode") },
                            )
                            FilterChip(
                                selected = state.isDecodeMode,
                                onClick = { if (!state.isDecodeMode) onToggleDecode() },
                                label = { Text(text = "Decode") },
                            )
                        }
                        when (state.activeTab) {
                            CodecTab.BASE64 -> {
                                FilterChip(
                                    selected = state.base64UrlSafe,
                                    onClick = onToggleBase64UrlSafe,
                                    label = { Text(text = "URL-safe") },
                                )
                                if (!state.isDecodeMode) {
                                    FilterChip(
                                        selected = state.base64NoPadding,
                                        onClick = onToggleBase64NoPadding,
                                        label = { Text(text = "No padding") },
                                    )
                                }
                            }
                            CodecTab.URL -> {
                                if (!state.isDecodeMode) {
                                    FilterChip(
                                        selected = state.urlUsePlusForSpace,
                                        onClick = onToggleUrlPlus,
                                        label = { Text(text = "+ for space") },
                                    )
                                }
                            }
                            CodecTab.HEX -> {
                                if (!state.isDecodeMode) {
                                    FilterChip(
                                        selected = state.hexSpacedUppercase,
                                        onClick = onToggleHexSpaced,
                                        label = { Text(text = "AA BB spaced") },
                                    )
                                }
                            }
                            CodecTab.JWT -> {
                                MetricChip(text = "Offline decode — signature not verified")
                            }
                        }
                    }
                }

                item {
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.inputText,
                                onValueChange = onInputChange,
                                placeholder = {
                                    Text(
                                        text = if (state.activeTab == CodecTab.JWT) {
                                            "Paste eyJhbGci..."
                                        } else {
                                            "Enter or paste text..."
                                        },
                                    )
                                },
                                minLines = 3,
                                maxLines = 8,
                                textStyle = LocalKerfTypography.current.monoPath,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                        if (clip.isNotBlank()) onInputChange(clip) else onShowMessage("Clipboard is empty")
                                    },
                                ) { Text(text = "Paste") }
                                if (state.activeTab != CodecTab.JWT && state.outputText.isNotEmpty()) {
                                    TextButton(onClick = onSwap) { Text(text = "Swap") }
                                }
                                TextButton(onClick = onClear, enabled = state.inputText.isNotEmpty()) {
                                    Text(text = "Clear")
                                }
                            }
                        }
                    }
                }

                if (state.errorMessage != null) {
                    item { KerfErrorCard(title = "Input error", message = state.errorMessage) }
                }

                if (state.activeTab != CodecTab.JWT && state.outputText.isNotEmpty()) {
                    item {
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(text = "Output", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                    TextButton(onClick = { copyText("output", state.outputText) }) {
                                        Text(text = "Copy")
                                    }
                                }
                                Text(
                                    text = state.outputText,
                                    style = LocalKerfTypography.current.monoPath,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                val jwt = state.jwtInspection
                if (state.activeTab == CodecTab.JWT && jwt != null && jwt.errorMessage == null) {
                    item {
                        val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US) }
                        OutlinedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    jwt.algorithm?.let { MetricChip(text = "alg: $it") }
                                    when (jwt.isExpired) {
                                        true -> MetricChip(
                                            text = "Expired",
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.error,
                                        )
                                        false -> MetricChip(
                                            text = "Active",
                                            containerColor = semantic.savingsContainer,
                                            contentColor = semantic.savings,
                                        )
                                        null -> Unit
                                    }
                                }
                                jwt.issuedAtMillis?.let {
                                    Text(text = "iat: ${fmt.format(Date(it))}", style = MaterialTheme.typography.bodySmall)
                                }
                                jwt.notBeforeMillis?.let {
                                    Text(text = "nbf: ${fmt.format(Date(it))}", style = MaterialTheme.typography.bodySmall)
                                }
                                jwt.expiresAtMillis?.let {
                                    Text(text = "exp: ${fmt.format(Date(it))}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    item {
                        JwtJsonCard(title = "Header", json = jwt.headerJson, onCopy = { copyText("JWT header", jwt.headerJson) })
                    }
                    item {
                        JwtJsonCard(title = "Payload", json = jwt.payloadJson, onCopy = { copyText("JWT payload", jwt.payloadJson) })
                    }
                    item {
                        JwtJsonCard(title = "Signature (Base64URL)", json = jwt.signatureBase64Url, onCopy = { copyText("JWT signature", jwt.signatureBase64Url) })
                    }
                }
                item { Spacer(modifier = Modifier.height(12.dp)) }
            }
        }
    }
}

@Composable
private fun JwtJsonCard(title: String, json: String, onCopy: () -> Unit) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = onCopy) { Text(text = "Copy") }
            }
            Text(
                text = json,
                style = LocalKerfTypography.current.monoPath,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            )
        }
    }
}
