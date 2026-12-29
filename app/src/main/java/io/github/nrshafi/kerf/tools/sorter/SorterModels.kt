package io.github.nrshafi.kerf.tools.sorter

import kotlinx.serialization.Serializable

@Serializable
enum class SortSourceId {
    DOWNLOADS,
    SCREENSHOTS,
}

@Serializable
data class SortRule(
    val id: String,
    val name: String,
    val source: SortSourceId,
    val extensions: List<String>,
    val destinationSubfolder: String,
    val enabled: Boolean = true,
    val groupByYearMonth: Boolean = false,
    val nameContains: String = "",
)

@Serializable
data class CustomSortSource(
    val id: String,
    val label: String,
    val path: String,
    val enabled: Boolean = true,
)

@Serializable
data class SorterConfig(
    val downloadsEnabled: Boolean = true,
    val screenshotsEnabled: Boolean = true,
    val rules: List<SortRule> = DefaultSortRules.allRules(),
    val customSources: List<CustomSortSource> = emptyList(),
)

data class PlannedMove(
    val id: String,
    val source: SortSourceId,
    val ruleId: String,
    val ruleName: String,
    val originalPath: String,
    val destinationPath: String,
    val fileName: String,
    val sizeBytes: Long,
    val destinationBucket: String,
    val included: Boolean = true,
)

data class SortPlan(
    val items: List<PlannedMove>,
    val skippedCount: Int,
) {
    val selectedItems: List<PlannedMove> get() = items.filter { it.included }
    val totalSelectedBytes: Long get() = selectedItems.sumOf { it.sizeBytes }
    val groupedCounts: Map<String, Int>
        get() = selectedItems.groupingBy { it.destinationBucket }.eachCount()
}

@Serializable
data class CompletedMove(
    val originalPath: String,
    val newPath: String,
    val sizeBytes: Long,
)

@Serializable
data class SortBatchRecord(
    val batchId: String,
    val timestampMillis: Long,
    val moves: List<CompletedMove>,
    val reverted: Boolean = false,
) {
    val totalBytes: Long get() = moves.sumOf { it.sizeBytes }
}

@Serializable
data class UndoJournal(
    val version: Int = 1,
    val batches: List<SortBatchRecord> = emptyList(),
)

data class SortExecutionOutcome(
    val batchId: String?,
    val movedCount: Int,
    val failedCount: Int,
    val totalBytes: Long,
)

data class UndoOutcome(
    val restoredCount: Int,
    val renamedCount: Int,
    val skippedMissingCount: Int,
    val failedCount: Int,
    val removedEmptyDirs: Int,
)

data class SorterUiState(
    val hasAllFilesAccess: Boolean = false,
    val config: SorterConfig = SorterConfig(),
    val excludedFolders: List<String> = emptyList(),
    val isWorking: Boolean = false,
    val activePlan: SortPlan? = null,
    val showDryRunSheet: Boolean = false,
    val undoBatches: List<SortBatchRecord> = emptyList(),
    val showUndoSheet: Boolean = false,
    val editingRule: SortRule? = null,
    val showAddRuleDialog: Boolean = false,
    val showAddSourceDialog: Boolean = false,
    val statusMessage: String? = null,
)
