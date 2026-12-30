package io.github.nrshafi.kerf.tools.ageradar

enum class AgeRadarCategory(val label: String) {
    ALL("All"),
    VIDEO("Video"),
    ARCHIVES("Archives"),
    AUDIO("Audio"),
    IMAGES("Images"),
    DOCUMENTS("Documents"),
    APKS("APKs"),
    OTHER("Other"),
}

enum class AgeRadarSort(val label: String) {
    LARGEST("Largest"),
    OLDEST("Oldest"),
    IMPACT_SCORE("Size × Age"),
}

data class AgedFileItem(
    val path: String,
    val name: String,
    val parentDisplay: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val ageDays: Long,
    val category: AgeRadarCategory,
)

data class AgeRadarScanResult(
    val items: List<AgedFileItem>,
    val totalBytes: Long,
    val scannedFiles: Int,
    val skippedSymlinks: Int,
)

sealed interface AgeRadarUiState {
    data object NeedsPermission : AgeRadarUiState

    data class Scanning(
        val scannedFiles: Int,
        val matchedFiles: Int,
    ) : AgeRadarUiState

    data class Ready(
        val result: AgeRadarScanResult,
        val minSizeMb: Int = 25,
        val minAgeDays: Int = 90,
        val categoryFilter: AgeRadarCategory = AgeRadarCategory.ALL,
        val sort: AgeRadarSort = AgeRadarSort.LARGEST,
        val selectedPaths: Set<String> = emptySet(),
        val showConfirmDialog: Boolean = false,
        val isMoving: Boolean = false,
        val statusMessage: String? = null,
    ) : AgeRadarUiState {
        val visibleItems: List<AgedFileItem>
            get() {
                val filtered = if (categoryFilter == AgeRadarCategory.ALL) {
                    result.items
                } else {
                    result.items.filter { it.category == categoryFilter }
                }
                return AgeRadarScanner.sortItems(filtered, sort)
            }

        val selectedBytes: Long
            get() = result.items.asSequence().filter { it.path in selectedPaths }.sumOf { it.sizeBytes }
    }

    data class Error(val message: String) : AgeRadarUiState
}
