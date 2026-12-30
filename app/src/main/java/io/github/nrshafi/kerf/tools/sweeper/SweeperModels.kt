package io.github.nrshafi.kerf.tools.sweeper

enum class SweeperItemKind(val label: String) {
    EMPTY_FOLDER("Empty folder"),
    ZERO_BYTE_FILE("0-byte file"),
}

enum class SweeperFilterTab(val label: String) {
    ALL("All"),
    EMPTY_FOLDERS("Empty folders"),
    ZERO_BYTE_FILES("0-byte files"),
}

data class SweeperCandidate(
    val path: String,
    val name: String,
    val parentPath: String,
    val kind: SweeperItemKind,
    val lastModifiedMillis: Long,
    val nestedEmptyDirCount: Int = 0,
)

data class SweeperScanSummary(
    val candidates: List<SweeperCandidate>,
    val skippedCount: Int,
    val scannedDirs: Int,
    val scannedFiles: Int,
)

sealed interface SweeperUiState {
    data object NeedsPermission : SweeperUiState

    data class Scanning(
        val scannedDirs: Int,
        val scannedFiles: Int,
    ) : SweeperUiState

    data class Ready(
        val summary: SweeperScanSummary,
        val activeTab: SweeperFilterTab = SweeperFilterTab.ALL,
        val selectedPaths: Set<String> = emptySet(),
        val showConfirmDialog: Boolean = false,
        val isDeleting: Boolean = false,
        val statusMessage: String? = null,
    ) : SweeperUiState {
        val visibleCandidates: List<SweeperCandidate>
            get() = when (activeTab) {
                SweeperFilterTab.ALL -> summary.candidates
                SweeperFilterTab.EMPTY_FOLDERS -> summary.candidates.filter { it.kind == SweeperItemKind.EMPTY_FOLDER }
                SweeperFilterTab.ZERO_BYTE_FILES -> summary.candidates.filter { it.kind == SweeperItemKind.ZERO_BYTE_FILE }
            }
    }

    data class Error(val message: String) : SweeperUiState
}
