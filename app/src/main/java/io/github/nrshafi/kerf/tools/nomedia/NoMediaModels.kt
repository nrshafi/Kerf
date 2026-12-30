package io.github.nrshafi.kerf.tools.nomedia

enum class NoMediaFilter(val label: String) {
    ALL("All"),
    HIDDEN("Hidden (.nomedia)"),
    VISIBLE("Visible"),
}

data class NoMediaFolderEntry(
    val folderPath: String,
    val displayPath: String,
    val hasNoMedia: Boolean,
    val mediaFileCount: Int,
    val isProtectedSystemOrKerf: Boolean,
)

sealed interface NoMediaToggleResult {
    data class Success(val folderPath: String, val nowHidden: Boolean) : NoMediaToggleResult
    data class Rejected(val reason: String) : NoMediaToggleResult
    data class Error(val message: String) : NoMediaToggleResult
}

sealed interface NoMediaUiState {
    data object NeedsPermission : NoMediaUiState

    data class Scanning(val scannedDirs: Int) : NoMediaUiState

    data class Ready(
        val entries: List<NoMediaFolderEntry>,
        val filter: NoMediaFilter = NoMediaFilter.ALL,
        val searchQuery: String = "",
        val statusMessage: String? = null,
    ) : NoMediaUiState {
        val visibleEntries: List<NoMediaFolderEntry>
            get() {
                val query = searchQuery.trim().lowercase()
                return entries.filter { entry ->
                    val matchesFilter = when (filter) {
                        NoMediaFilter.ALL -> true
                        NoMediaFilter.HIDDEN -> entry.hasNoMedia
                        NoMediaFilter.VISIBLE -> !entry.hasNoMedia
                    }
                    val matchesQuery = query.isEmpty() ||
                        entry.displayPath.lowercase().contains(query) ||
                        entry.folderPath.lowercase().contains(query)
                    matchesFilter && matchesQuery
                }
            }

        val hiddenCount: Int
            get() = entries.count { it.hasNoMedia }
    }

    data class Error(val message: String) : NoMediaUiState
}
