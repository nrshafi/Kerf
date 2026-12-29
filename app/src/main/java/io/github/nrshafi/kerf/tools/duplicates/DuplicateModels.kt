package io.github.nrshafi.kerf.tools.duplicates

enum class DuplicateScanStage(val label: String) {
    WALKING_SIZES("Scanning file sizes"),
    PARTIAL_HASHING("Checking partial hashes"),
    FULL_HASHING("Verifying full SHA-256"),
}

data class DuplicateScanProgress(
    val stage: DuplicateScanStage,
    val scannedFiles: Int,
    val candidateFiles: Int,
    val hashedFiles: Int,
    val groupsFound: Int,
    val skippedCount: Int,
)

data class DuplicateFile(
    val path: String,
    val name: String,
    val parentPath: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
)

data class DuplicateGroup(
    val sha256: String,
    val sizeBytes: Long,
    val files: List<DuplicateFile>,
) {
    val reclaimableBytes: Long
        get() = sizeBytes.coerceAtLeast(0L) * (files.size - 1).coerceAtLeast(0)
}

data class DuplicateScanResult(
    val groups: List<DuplicateGroup>,
    val scannedFiles: Int,
    val skippedCount: Int,
) {
    val totalReclaimableBytes: Long
        get() = groups.sumOf { it.reclaimableBytes }
}

sealed interface DuplicatesUiState {
    data object NeedsPermission : DuplicatesUiState
    data object Idle : DuplicatesUiState
    data class Scanning(val progress: DuplicateScanProgress) : DuplicatesUiState
    data class Loaded(
        val groups: List<DuplicateGroup>,
        val scannedFiles: Int,
        val skippedCount: Int,
        val selectedPaths: Set<String> = emptySet(),
        val showConfirmTrashDialog: Boolean = false,
        val isMovingToTrash: Boolean = false,
        val statusMessage: String? = null,
    ) : DuplicatesUiState {
        val totalReclaimableBytes: Long
            get() = groups.sumOf { it.reclaimableBytes }

        val selectedBytes: Long
            get() {
                var total = 0L
                for (group in groups) {
                    for (file in group.files) {
                        if (file.path in selectedPaths) {
                            total += file.sizeBytes.coerceAtLeast(0L)
                        }
                    }
                }
                return total
            }
    }

    data class Error(val message: String) : DuplicatesUiState
}

/**
 * Enforces the safety invariant that every duplicate group keeps at least one copy unselected.
 */
object DuplicateSelectionGuard {
    data class ToggleOutcome(
        val selectedPaths: Set<String>,
        val blockedLastCopy: Boolean,
    )

    fun toggleSelection(
        groups: List<DuplicateGroup>,
        currentSelected: Set<String>,
        groupId: String,
        path: String,
    ): ToggleOutcome {
        if (path in currentSelected) {
            return ToggleOutcome(
                selectedPaths = currentSelected - path,
                blockedLastCopy = false,
            )
        }
        val group = groups.firstOrNull { it.sha256 == groupId }
            ?: return ToggleOutcome(selectedPaths = currentSelected, blockedLastCopy = false)
        if (group.files.none { it.path == path }) {
            return ToggleOutcome(selectedPaths = currentSelected, blockedLastCopy = false)
        }
        val selectedInGroup = group.files.count { it.path in currentSelected }
        if (selectedInGroup + 1 >= group.files.size) {
            return ToggleOutcome(
                selectedPaths = currentSelected,
                blockedLastCopy = true,
            )
        }
        return ToggleOutcome(
            selectedPaths = currentSelected + path,
            blockedLastCopy = false,
        )
    }

    fun selectKeepOldest(groups: List<DuplicateGroup>): Set<String> {
        val selected = LinkedHashSet<String>()
        for (group in groups) {
            if (group.files.size < 2) continue
            val sorted = group.files.sortedWith(compareBy<DuplicateFile>({ it.lastModifiedMillis }, { it.path }))
            for (i in 1 until sorted.size) {
                selected.add(sorted[i].path)
            }
        }
        return selected
    }

    fun selectKeepNewest(groups: List<DuplicateGroup>): Set<String> {
        val selected = LinkedHashSet<String>()
        for (group in groups) {
            if (group.files.size < 2) continue
            val sorted = group.files.sortedWith(compareByDescending<DuplicateFile>({ it.lastModifiedMillis }).thenBy { it.path })
            for (i in 1 until sorted.size) {
                selected.add(sorted[i].path)
            }
        }
        return selected
    }

    fun isLastProtectedCopy(
        group: DuplicateGroup,
        path: String,
        selectedPaths: Set<String>,
    ): Boolean {
        if (path in selectedPaths) return false
        val selectedInGroup = group.files.count { it.path in selectedPaths }
        return selectedInGroup >= group.files.size - 1
    }

    fun sanitizeForDeletion(
        groups: List<DuplicateGroup>,
        selectedPaths: Set<String>,
    ): Set<String> {
        val allowed = LinkedHashSet<String>()
        for (group in groups) {
            if (group.files.size < 2) continue
            val requested = group.files.filter { it.path in selectedPaths }
            val maxDeletable = (group.files.size - 1).coerceAtLeast(0)
            for (i in 0 until minOf(requested.size, maxDeletable)) {
                allowed.add(requested[i].path)
            }
        }
        return allowed
    }
}
