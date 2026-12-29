package io.github.nrshafi.kerf.core.storage

import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.atomic.AtomicReference

/**
 * Segment-aware path exclusion matcher. Normalizes all paths so `/Work` never matches `/Work2`,
 * and [blocksDeletion] also protects ancestors containing an excluded folder.
 */
class ExclusionMatcher(rawPaths: Collection<String>) {
    private val excludedRoots: List<Path> = rawPaths
        .mapNotNull { raw -> normalizePathOrNull(raw) }
        .distinct()
        .sortedBy { it.toString() }

    val normalizedPaths: List<String> = excludedRoots.map { it.toString() }

    fun isExcluded(path: Path): Boolean {
        if (excludedRoots.isEmpty()) return false
        val normalized = path.toAbsolutePath().normalize()
        return excludedRoots.any { excl -> normalized.startsWith(excl) }
    }

    fun isExcludedString(rawPath: String): Boolean {
        val parsed = normalizePathOrNull(rawPath) ?: return false
        return isExcluded(parsed)
    }

    fun containsExcludedDescendant(dirPath: Path): Boolean {
        if (excludedRoots.isEmpty()) return false
        val normalized = dirPath.toAbsolutePath().normalize()
        return excludedRoots.any { excl -> excl.startsWith(normalized) }
    }

    fun blocksDeletion(target: Path): Boolean = isExcluded(target) || containsExcludedDescendant(target)

    companion object {
        fun normalizePathOrNull(raw: String): Path? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.contains('\u0000')) return null
            return try {
                Paths.get(trimmed).toAbsolutePath().normalize()
            } catch (_: InvalidPathException) {
                null
            }
        }
    }
}

/**
 * Thread-safe in-memory holder of the active [ExclusionMatcher], synced from DataStore off-main
 * and updated immediately when the user edits excluded folders.
 */
class ExclusionRegistry(initialPaths: Collection<String> = emptyList()) {
    private val matcherRef = AtomicReference(ExclusionMatcher(initialPaths))

    fun update(paths: Collection<String>) {
        matcherRef.set(ExclusionMatcher(paths))
    }

    fun isExcluded(path: Path): Boolean = matcherRef.get().isExcluded(path)

    fun blocksDeletion(path: Path): Boolean = matcherRef.get().blocksDeletion(path)

    fun currentPaths(): List<String> = matcherRef.get().normalizedPaths
}
