package io.github.nrshafi.kerf.tools.neardupes

enum class SimilaritySensitivity(val label: String, val maxHamming: Int) {
    STRICT("Strict (≤4)", 4),
    BALANCED("Balanced (≤8)", 8),
    LOOSE("Loose (≤12)", 12),
}

enum class NearDupeFolderPreset(val label: String, val relativePaths: List<String>) {
    ALL_PHOTOS("DCIM + Pictures", listOf("DCIM", "Pictures")),
    CAMERA("Camera", listOf("DCIM/Camera")),
    SCREENSHOTS("Screenshots", listOf("Pictures/Screenshots")),
    DOWNLOADS("Downloads", listOf("Download")),
}

data class HashedPhoto(
    val path: String,
    val name: String,
    val parentDisplay: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val width: Int,
    val height: Int,
    val dHash: Long,
) {
    val pixelCount: Long
        get() = width.toLong() * height.toLong()
}

data class NearDuplicateGroup(
    val groupId: String,
    val photos: List<HashedPhoto>,
    val maxPairDistance: Int,
) {
    val reclaimableBytes: Long
        get() {
            if (photos.size <= 1) return 0L
            val largest = photos.maxOf { it.sizeBytes }
            return (photos.sumOf { it.sizeBytes } - largest).coerceAtLeast(0L)
        }
}

sealed interface NearDuplicatesUiState {
    data object NeedsPermission : NearDuplicatesUiState

    data class Scanning(
        val hashedCount: Int,
        val totalDiscovered: Int,
    ) : NearDuplicatesUiState

    data class Ready(
        val preset: NearDupeFolderPreset,
        val sensitivity: SimilaritySensitivity,
        val allHashedPhotos: List<HashedPhoto>,
        val groups: List<NearDuplicateGroup>,
        val selectedPaths: Set<String> = emptySet(),
        val truncated: Boolean = false,
        val skippedSymlinks: Int = 0,
        val showConfirmDialog: Boolean = false,
        val isMoving: Boolean = false,
        val statusMessage: String? = null,
    ) : NearDuplicatesUiState {
        val totalReclaimableBytes: Long
            get() = groups.sumOf { it.reclaimableBytes }

        val selectedBytes: Long
            get() = groups.asSequence()
                .flatMap { it.photos.asSequence() }
                .filter { it.path in selectedPaths }
                .sumOf { it.sizeBytes }
    }

    data class Error(val message: String) : NearDuplicatesUiState
}
