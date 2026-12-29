package io.github.nrshafi.kerf.tools.treemap

import java.util.PriorityQueue

enum class TreemapSortOrder(val label: String) {
    SIZE_DESC("Largest"),
    NAME_ASC("Name"),
    MODIFIED_DESC("Newest"),
    FILES_DESC("Most files"),
}

enum class TreemapViewTab(val label: String) {
    FOLDERS("Treemap & folders"),
    LARGEST_FILES("Largest files"),
}

data class CategoryBreakdownSlice(
    val category: TreemapCategory,
    val label: String,
    val sizeBytes: Long,
    val fileCount: Int,
    val fraction: Float,
)

/**
 * Pure Kotlin storage analytics helpers (category breakdown, top largest files, filtering/sorting).
 */
object StorageInsights {
    fun categoryBreakdown(root: StorageNode): List<CategoryBreakdownSlice> {
        val bytesByCat = mutableMapOf<TreemapCategory, Long>()
        val countByCat = mutableMapOf<TreemapCategory, Int>()

        fun visit(node: StorageNode) {
            if (node.isSyntheticOther) return
            if (node.isDirectory) {
                for (child in node.children) {
                    visit(child)
                }
            } else if (node.sizeBytes > 0L) {
                val cat = TreemapClassifier.classify(node)
                bytesByCat[cat] = (bytesByCat[cat] ?: 0L) + node.sizeBytes
                countByCat[cat] = (countByCat[cat] ?: 0) + 1
            }
        }
        visit(root)

        val total = bytesByCat.values.sum().coerceAtLeast(1L)
        return bytesByCat.entries
            .filter { it.value > 0L }
            .sortedByDescending { it.value }
            .map { (cat, bytes) ->
                CategoryBreakdownSlice(
                    category = cat,
                    label = categoryLabel(cat),
                    sizeBytes = bytes,
                    fileCount = countByCat[cat] ?: 0,
                    fraction = (bytes.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f),
                )
            }
    }

    fun topLargestFiles(root: StorageNode, limit: Int = 50): List<StorageNode> {
        if (limit <= 0) return emptyList()
        val heap = PriorityQueue<StorageNode>(limit + 1, compareBy<StorageNode> { it.sizeBytes }.thenBy { it.path })

        fun visit(node: StorageNode) {
            if (node.isSyntheticOther) return
            if (node.isDirectory) {
                for (child in node.children) {
                    visit(child)
                }
            } else if (node.sizeBytes > 0L) {
                if (heap.size < limit) {
                    heap.offer(node)
                } else {
                    val smallest = heap.peek()
                    if (smallest != null && node.sizeBytes > smallest.sizeBytes) {
                        heap.poll()
                        heap.offer(node)
                    }
                }
            }
        }
        visit(root)
        return heap.sortedWith(compareByDescending<StorageNode> { it.sizeBytes }.thenBy { it.name.lowercase() })
    }

    fun filterAndSort(
        nodes: List<StorageNode>,
        query: String,
        sortOrder: TreemapSortOrder,
    ): List<StorageNode> {
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            nodes
        } else {
            nodes.filter { it.name.contains(trimmed, ignoreCase = true) }
        }
        return when (sortOrder) {
            TreemapSortOrder.SIZE_DESC -> filtered.sortedWith(
                compareByDescending<StorageNode> { it.sizeBytes }.thenBy { it.name.lowercase() },
            )
            TreemapSortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
            TreemapSortOrder.MODIFIED_DESC -> filtered.sortedWith(
                compareByDescending<StorageNode> { it.lastModifiedMillis }.thenByDescending { it.sizeBytes },
            )
            TreemapSortOrder.FILES_DESC -> filtered.sortedWith(
                compareByDescending<StorageNode> { it.fileCount }.thenByDescending { it.sizeBytes },
            )
        }
    }

    private fun categoryLabel(category: TreemapCategory): String = when (category) {
        TreemapCategory.DIRECTORY -> "Folders"
        TreemapCategory.VIDEO -> "Video"
        TreemapCategory.IMAGE -> "Images"
        TreemapCategory.AUDIO -> "Audio"
        TreemapCategory.ARCHIVE_APK -> "Archives/APK"
        TreemapCategory.OTHER -> "Other"
    }
}
