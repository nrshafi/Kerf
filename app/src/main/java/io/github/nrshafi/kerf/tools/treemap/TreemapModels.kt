package io.github.nrshafi.kerf.tools.treemap

data class StorageNode(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val fileCount: Int,
    val lastModifiedMillis: Long,
    val extension: String,
    val children: List<StorageNode> = emptyList(),
    val isSyntheticOther: Boolean = false,
)

data class TreemapRect(
    val node: StorageNode,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

enum class TreemapCategory {
    DIRECTORY,
    VIDEO,
    IMAGE,
    AUDIO,
    ARCHIVE_APK,
    OTHER,
}

object TreemapClassifier {
    private val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "m4v")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "svg", "dng")
    private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "amr")
    private val archiveExtensions = setOf("zip", "7z", "rar", "tar", "gz", "bz2", "xz", "apk", "apks", "xapk", "apkm")

    fun classify(node: StorageNode): TreemapCategory {
        if (node.isSyntheticOther) return TreemapCategory.OTHER
        if (node.isDirectory) return TreemapCategory.DIRECTORY
        return when (node.extension.lowercase()) {
            in videoExtensions -> TreemapCategory.VIDEO
            in imageExtensions -> TreemapCategory.IMAGE
            in audioExtensions -> TreemapCategory.AUDIO
            in archiveExtensions -> TreemapCategory.ARCHIVE_APK
            else -> TreemapCategory.OTHER
        }
    }
}

data class ScanProgress(
    val scannedFiles: Int,
    val scannedBytes: Long,
    val currentDirName: String,
    val skippedCount: Int,
)

sealed interface TreemapUiState {
    data object NeedsPermission : TreemapUiState
    data object Idle : TreemapUiState
    data class Scanning(val progress: ScanProgress) : TreemapUiState
    data class Loaded(
        val root: StorageNode,
        val breadcrumbPaths: List<String>,
        val currentNode: StorageNode,
        val rects: List<TreemapRect>,
        val skippedCount: Int,
        val activeTab: TreemapViewTab = TreemapViewTab.FOLDERS,
        val sortOrder: TreemapSortOrder = TreemapSortOrder.SIZE_DESC,
        val searchQuery: String = "",
        val categoryBreakdown: List<CategoryBreakdownSlice> = emptyList(),
        val largestFiles: List<StorageNode> = emptyList(),
        val selectedFile: StorageNode? = null,
        val pendingDeleteNode: StorageNode? = null,
        val statusMessage: String? = null,
    ) : TreemapUiState
    data class Error(val message: String) : TreemapUiState
}
