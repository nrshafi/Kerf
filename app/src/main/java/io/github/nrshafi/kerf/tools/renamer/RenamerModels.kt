package io.github.nrshafi.kerf.tools.renamer

import kotlinx.serialization.Serializable

enum class RenameCaseMode(val label: String) {
    UNCHANGED("Keep case"),
    LOWERCASE("lowercase"),
    UPPERCASE("UPPERCASE"),
    TITLE_CASE("Title Case"),
}

data class RenameConfig(
    val prefix: String = "",
    val suffix: String = "",
    val findText: String = "",
    val replaceText: String = "",
    val useRegex: Boolean = false,
    val caseMode: RenameCaseMode = RenameCaseMode.UNCHANGED,
    val numberingEnabled: Boolean = false,
    val startNumber: Int = 1,
    val padDigits: Int = 2,
    val datePrefixEnabled: Boolean = false,
    val extensionFilter: String = "",
)

data class RenameSourceFile(
    val path: String,
    val name: String,
    val lastModifiedMillis: Long,
)

data class PlannedRename(
    val originalPath: String,
    val originalName: String,
    val targetPath: String,
    val targetName: String,
    val conflictError: String? = null,
    val unchanged: Boolean = false,
)

data class RenamePlan(
    val items: List<PlannedRename> = emptyList(),
    val conflictCount: Int = 0,
    val unchangedCount: Int = 0,
    val regexError: String? = null,
) {
    val activeRenames: List<PlannedRename>
        get() = items.filter { !it.unchanged && it.conflictError == null }

    val canApply: Boolean
        get() = regexError == null && conflictCount == 0 && activeRenames.isNotEmpty()
}

@Serializable
data class CompletedRename(
    val originalPath: String,
    val newPath: String,
)

@Serializable
data class RenameBatchRecord(
    val batchId: String,
    val timestampMillis: Long,
    val folderPath: String,
    val renames: List<CompletedRename>,
    val reverted: Boolean = false,
)

@Serializable
data class RenameUndoJournal(
    val version: Int = 1,
    val batches: List<RenameBatchRecord> = emptyList(),
)

data class RenameExecutionResult(
    val succeeded: Int,
    val skipped: Int,
    val batchId: String?,
)

data class RenamerUiState(
    val hasAllFilesAccess: Boolean = false,
    val selectedFolderPath: String = "",
    val config: RenameConfig = RenameConfig(),
    val sourceFiles: List<RenameSourceFile> = emptyList(),
    val plan: RenamePlan = RenamePlan(),
    val undoBatches: List<RenameBatchRecord> = emptyList(),
    val isLoading: Boolean = false,
    val isApplying: Boolean = false,
    val showUndoSheet: Boolean = false,
    val statusMessage: String? = null,
)
