package io.github.nrshafi.kerf.tools.counter.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.nrshafi.kerf.core.designsystem.LocalKerfColors

data class CounterAccentPair(
    val container: Color,
    val content: Color,
)

@Composable
fun counterAccentFor(index: Int): CounterAccentPair {
    val scheme = MaterialTheme.colorScheme
    val semantic = LocalKerfColors.current
    val normalized = ((index % 6) + 6) % 6
    return when (normalized) {
        0 -> CounterAccentPair(scheme.primaryContainer, scheme.onPrimaryContainer)
        1 -> CounterAccentPair(semantic.savingsContainer, semantic.savings)
        2 -> CounterAccentPair(scheme.tertiaryContainer, scheme.onTertiaryContainer)
        3 -> CounterAccentPair(semantic.treemapAudioContainer, semantic.treemapAudioContent)
        4 -> CounterAccentPair(semantic.treemapArchiveContainer, semantic.treemapArchiveContent)
        else -> CounterAccentPair(scheme.secondaryContainer, scheme.onSecondaryContainer)
    }
}
