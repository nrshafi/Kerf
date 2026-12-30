package io.github.nrshafi.kerf.tools.folderdiff

enum class DiffEntryStatus(val label: String) {
    ADDED("Added"),
    REMOVED("Removed"),
    MODIFIED("Modified"),
    IDENTICAL("Identical"),
}

enum class FolderDiffMode(val label: String) {
    FAST_META("Fast size+time"),
    DEEP_SHA256("Deep SHA-256"),
}

enum class FolderDiffFilterTab(val label: String) {
    CHANGES("Changes"),
    ADDED("Added"),
    REMOVED("Removed"),
    MODIFIED("Modified"),
    IDENTICAL("Identical"),
}

data class FolderDiffEntry(
    val relativePath: String,
    val status: DiffEntryStatus,
    val leftSizeBytes: Long?,
    val rightSizeBytes: Long?,
    val leftModifiedMillis: Long?,
    val rightModifiedMillis: Long?,
    val detail: String,
)

data class FolderDiffSummary(
    val entries: List<FolderDiffEntry>,
    val addedCount: Int,
    val removedCount: Int,
    val modifiedCount: Int,
    val identicalCount: Int,
    val truncated: Boolean,
    val skippedSymlinks: Int,
)

data class FolderDiffUiState(
    val hasAllFilesAccess: Boolean = false,
    val leftPath: String = "",
    val rightPath: String = "",
    val mode: FolderDiffMode = FolderDiffMode.FAST_META,
    val isComparing: Boolean = false,
    val summary: FolderDiffSummary? = null,
    val activeTab: FolderDiffFilterTab = FolderDiffFilterTab.CHANGES,
    val searchQuery: String = "",
    val errorMessage: String? = null,
    val statusMessage: String? = null,
) {
    val visibleEntries: List<FolderDiffEntry>
        get() {
            val all = summary?.entries.orEmpty()
            val query = searchQuery.trim().lowercase()
            return all.filter { entry ->
                val matchesTab = when (activeTab) {
                    FolderDiffFilterTab.CHANGES -> entry.status != DiffEntryStatus.IDENTICAL
                    FolderDiffFilterTab.ADDED -> entry.status == DiffEntryStatus.ADDED
                    FolderDiffFilterTab.REMOVED -> entry.status == DiffEntryStatus.REMOVED
                    FolderDiffFilterTab.MODIFIED -> entry.status == DiffEntryStatus.MODIFIED
                    FolderDiffFilterTab.IDENTICAL -> entry.status == DiffEntryStatus.IDENTICAL
                }
                val matchesQuery = query.isEmpty() || entry.relativePath.lowercase().contains(query)
                matchesTab && matchesQuery
            }
        }
}
