package io.github.nrshafi.kerf.core.storage

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.nio.file.InvalidPathException
import java.nio.file.Path

/**
 * Resolves SAF document-tree URIs and user-entered relative/absolute folder paths strictly within
 * the primary external storage root, rejecting traversal and the storage root itself.
 */
object SafTreePathResolver {
    private const val EXTERNAL_TREE_PREFIX = "content://com.android.externalstorage.documents/tree/"

    fun resolvePrimaryExternalTreePath(
        treeUriString: String,
        externalStorageRoot: Path,
    ): String? {
        if (!treeUriString.startsWith(EXTERNAL_TREE_PREFIX)) return null
        val rawDocId = treeUriString
            .removePrefix(EXTERNAL_TREE_PREFIX)
            .substringBefore("/document/")
            .substringBefore('?')
            .substringBefore('#')
        if (rawDocId.isBlank()) return null

        val decoded = try {
            URLDecoder.decode(rawDocId, StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (!decoded.startsWith("primary:", ignoreCase = true)) return null
        val relative = decoded.substringAfter(':').trimStart('/')
        return resolveRelativePath(relative, externalStorageRoot)
    }

    fun resolveUserFolderInput(
        rawInput: String,
        externalStorageRoot: Path,
    ): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.contains('\u0000')) return null
        if (trimmed.startsWith(EXTERNAL_TREE_PREFIX)) {
            return resolvePrimaryExternalTreePath(trimmed, externalStorageRoot)
        }
        val rootNorm = externalStorageRoot.toAbsolutePath().normalize()
        val relative = if (trimmed.startsWith("/")) {
            val candidate = try {
                java.nio.file.Paths.get(trimmed).toAbsolutePath().normalize()
            } catch (_: InvalidPathException) {
                return null
            }
            if (!candidate.startsWith(rootNorm) || candidate == rootNorm) return null
            rootNorm.relativize(candidate).toString()
        } else {
            trimmed
        }
        return resolveRelativePath(relative, rootNorm)
    }

    private fun resolveRelativePath(relative: String, externalStorageRoot: Path): String? {
        val clean = relative.trim().trimStart('/').trimEnd('/')
        if (clean.isEmpty() || clean.contains('\u0000')) return null
        val segments = clean.split('/', '\\')
        if (segments.any { it == ".." || it.isBlank() }) return null

        val rootNorm = externalStorageRoot.toAbsolutePath().normalize()
        val resolved = try {
            rootNorm.resolve(clean).toAbsolutePath().normalize()
        } catch (_: InvalidPathException) {
            return null
        }
        if (!resolved.startsWith(rootNorm) || resolved == rootNorm) return null
        return resolved.toString()
    }
}
