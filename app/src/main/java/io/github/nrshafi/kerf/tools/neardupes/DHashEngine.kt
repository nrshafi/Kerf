package io.github.nrshafi.kerf.tools.neardupes

import java.util.Locale

object DHashEngine {
    const val GRID_WIDTH = 9
    const val GRID_HEIGHT = 8
    const val REQUIRED_SAMPLES = GRID_WIDTH * GRID_HEIGHT

    /**
     * Computes a 64-bit difference hash (dHash) from 9x8 grayscale luminance samples.
     */
    fun computeDHash(luma9x8: IntArray): Long {
        require(luma9x8.size == REQUIRED_SAMPLES) { "Expected $REQUIRED_SAMPLES luminance samples, got ${luma9x8.size}" }
        var hash = 0L
        var bitIndex = 0
        for (y in 0 until GRID_HEIGHT) {
            val rowOffset = y * GRID_WIDTH
            for (x in 0 until (GRID_WIDTH - 1)) {
                if (luma9x8[rowOffset + x] > luma9x8[rowOffset + x + 1]) {
                    hash = hash or (1L shl bitIndex)
                }
                bitIndex++
            }
        }
        return hash
    }

    /**
     * Converts 9x8 ARGB pixels into integer BT.601 luminance and computes the 64-bit dHash.
     */
    fun computeDHashFromArgb9x8(argbPixels: IntArray): Long {
        require(argbPixels.size == REQUIRED_SAMPLES) { "Expected $REQUIRED_SAMPLES ARGB pixels, got ${argbPixels.size}" }
        val luma = IntArray(REQUIRED_SAMPLES)
        for (i in 0 until REQUIRED_SAMPLES) {
            val pixel = argbPixels[i]
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            luma[i] = (77 * r + 150 * g + 29 * b) shr 8
        }
        return computeDHash(luma)
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun groupBySimilarity(
        photos: List<HashedPhoto>,
        maxHammingDistance: Int,
    ): List<NearDuplicateGroup> {
        val n = photos.size
        if (n < 2) return emptyList()

        val parent = IntArray(n) { it }
        val rank = IntArray(n)
        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra == rb) return
            when {
                rank[ra] < rank[rb] -> parent[ra] = rb
                rank[ra] > rank[rb] -> parent[rb] = ra
                else -> {
                    parent[rb] = ra
                    rank[ra]++
                }
            }
        }

        for (i in 0 until n) {
            val hashI = photos[i].dHash
            for (j in i + 1 until n) {
                if (hammingDistance(hashI, photos[j].dHash) <= maxHammingDistance) {
                    union(i, j)
                }
            }
        }

        val clusters = LinkedHashMap<Int, MutableList<HashedPhoto>>()
        for (i in 0 until n) {
            val root = find(i)
            clusters.getOrPut(root) { mutableListOf() }.add(photos[i])
        }

        val groups = mutableListOf<NearDuplicateGroup>()
        for ((_, list) in clusters) {
            if (list.size < 2) continue
            val sorted = list.sortedWith(
                compareByDescending<HashedPhoto> { it.pixelCount }
                    .thenByDescending { it.sizeBytes }
                    .thenByDescending { it.lastModifiedMillis }
                    .thenBy { it.path },
            )
            var maxDist = 0
            for (i in sorted.indices) {
                for (j in i + 1 until sorted.size) {
                    val d = hammingDistance(sorted[i].dHash, sorted[j].dHash)
                    if (d > maxDist) maxDist = d
                }
            }
            val groupId = String.format(Locale.US, "%016x", sorted.first().dHash) + "_" + sorted.first().path.hashCode()
            groups.add(
                NearDuplicateGroup(
                    groupId = groupId,
                    photos = sorted,
                    maxPairDistance = maxDist,
                ),
            )
        }

        return groups.sortedWith(
            compareByDescending<NearDuplicateGroup> { it.reclaimableBytes }
                .thenByDescending { it.photos.size }
                .thenBy { it.groupId },
        )
    }
}

object NearDuplicateSelectionGuard {
    fun canSelect(
        group: NearDuplicateGroup,
        currentSelected: Set<String>,
        candidatePath: String,
    ): Boolean {
        if (candidatePath in currentSelected) return true
        val selectedInGroup = group.photos.count { it.path in currentSelected }
        return selectedInGroup < group.photos.size - 1
    }

    fun toggle(
        groups: List<NearDuplicateGroup>,
        currentSelected: Set<String>,
        candidatePath: String,
    ): Set<String> {
        if (candidatePath in currentSelected) {
            return currentSelected - candidatePath
        }
        val group = groups.firstOrNull { g -> g.photos.any { it.path == candidatePath } } ?: return currentSelected
        return if (canSelect(group, currentSelected, candidatePath)) {
            currentSelected + candidatePath
        } else {
            currentSelected
        }
    }

    fun selectKeepBest(groups: List<NearDuplicateGroup>): Set<String> {
        val result = LinkedHashSet<String>()
        for (group in groups) {
            if (group.photos.size < 2) continue
            // group.photos is already sorted best (largest resolution, size, newest) first.
            group.photos.drop(1).forEach { result.add(it.path) }
        }
        return result
    }

    fun selectKeepNewest(groups: List<NearDuplicateGroup>): Set<String> {
        val result = LinkedHashSet<String>()
        for (group in groups) {
            if (group.photos.size < 2) continue
            val kept = group.photos.maxWithOrNull(
                compareBy<HashedPhoto> { it.lastModifiedMillis }
                    .thenBy { it.pixelCount }
                    .thenBy { it.path },
            ) ?: group.photos.first()
            group.photos.filter { it.path != kept.path }.forEach { result.add(it.path) }
        }
        return result
    }

    fun sanitizeForDeletion(
        groups: List<NearDuplicateGroup>,
        currentSelected: Set<String>,
    ): Set<String> {
        val safe = LinkedHashSet<String>()
        for (group in groups) {
            val selectedInGroup = group.photos.filter { it.path in currentSelected }
            if (selectedInGroup.isEmpty()) continue
            val maxAllowed = (group.photos.size - 1).coerceAtLeast(0)
            selectedInGroup.take(maxAllowed).forEach { safe.add(it.path) }
        }
        return safe
    }
}
