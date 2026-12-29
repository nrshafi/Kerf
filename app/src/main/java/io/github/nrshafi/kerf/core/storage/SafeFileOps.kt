package io.github.nrshafi.kerf.core.storage

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes

data class DeleteSummary(
    val deletedFiles: Int,
    val deletedBytes: Long,
    val skippedSymlinks: Int,
)

object SafeFileOps {
    /**
     * Resolves a collision-free path inside [targetDir] using "name (1).ext", "name (2).ext", etc.
     * Tracks reserved paths in [reservedPaths] so items in the same batch never collide.
     */
    fun resolveUniquePath(
        targetDir: Path,
        fileName: String,
        reservedPaths: MutableSet<String> = mutableSetOf(),
        suffixTemplate: (Int) -> String = { " ($it)" },
    ): Path {
        val (stem, ext) = splitName(fileName)
        val initialCandidate = targetDir.resolve(fileName)
        val initialKey = normalizedKey(initialCandidate)
        if (!existsNoFollow(initialCandidate) && initialKey !in reservedPaths) {
            reservedPaths.add(initialKey)
            return initialCandidate
        }

        var counter = 1
        while (counter < 10_000) {
            val candidateName = "$stem${suffixTemplate(counter)}$ext"
            val candidate = targetDir.resolve(candidateName)
            val key = normalizedKey(candidate)
            if (!existsNoFollow(candidate) && key !in reservedPaths) {
                reservedPaths.add(key)
                return candidate
            }
            counter++
        }
        throw IOException("Could not find an available filename for $fileName in $targetDir")
    }

    fun splitName(fileName: String): Pair<String, String> {
        val dotIndex = fileName.lastIndexOf('.')
        return if (dotIndex > 0 && dotIndex < fileName.lastIndex) {
            fileName.substring(0, dotIndex) to fileName.substring(dotIndex)
        } else {
            fileName to ""
        }
    }

    /**
     * Writes UTF-8 text atomically to [target] via a sibling .tmp file and move-replace.
     */
    fun writeTextAtomically(target: Path, content: String) {
        val parent = target.parent ?: throw IOException("Target path has no parent directory: $target")
        Files.createDirectories(parent)
        val tmp = parent.resolve(".${target.fileName}.tmp")
        Files.newOutputStream(tmp).use { out ->
            out.write(content.toByteArray(StandardCharsets.UTF_8))
            out.flush()
        }
        try {
            Files.move(
                tmp,
                target,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /**
     * Moves [source] to [destination], falling back to copy + size verification + delete when
     * atomic/direct rename fails across volumes or filesystems.
     */
    fun moveWithFallback(
        source: Path,
        destination: Path,
        allowOverwrite: Boolean = false,
    ): Long {
        if (Files.isSymbolicLink(source)) {
            throw IOException("Refusing to move symbolic link: $source")
        }
        if (!allowOverwrite && existsNoFollow(destination)) {
            throw IOException("Destination already exists: $destination")
        }
        val expectedSize = Files.size(source)
        val destParent = destination.parent
        if (destParent != null) {
            Files.createDirectories(destParent)
        }
        try {
            if (allowOverwrite) {
                Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING)
            } else {
                Files.move(source, destination)
            }
        } catch (_: AtomicMoveNotSupportedException) {
            copyVerifyAndDelete(source, destination, expectedSize, allowOverwrite)
        } catch (_: IOException) {
            copyVerifyAndDelete(source, destination, expectedSize, allowOverwrite)
        }
        return expectedSize
    }

    private fun copyVerifyAndDelete(
        source: Path,
        destination: Path,
        expectedSize: Long,
        allowOverwrite: Boolean,
    ) {
        val optionsWithAttrs = if (allowOverwrite) {
            arrayOf(StandardCopyOption.COPY_ATTRIBUTES, StandardCopyOption.REPLACE_EXISTING)
        } else {
            arrayOf(StandardCopyOption.COPY_ATTRIBUTES)
        }
        val optionsWithoutAttrs = if (allowOverwrite) {
            arrayOf(StandardCopyOption.REPLACE_EXISTING)
        } else {
            emptyArray()
        }
        try {
            Files.copy(source, destination, *optionsWithAttrs)
        } catch (_: IOException) {
            if (!allowOverwrite) {
                Files.deleteIfExists(destination)
            }
            Files.copy(source, destination, *optionsWithoutAttrs)
            try {
                val mtime = Files.getLastModifiedTime(source, LinkOption.NOFOLLOW_LINKS)
                Files.setLastModifiedTime(destination, mtime)
            } catch (_: IOException) {
                // Best-effort timestamp preservation across FUSE mounts.
            }
        }
        val actualSize = Files.size(destination)
        if (actualSize != expectedSize) {
            Files.deleteIfExists(destination)
            throw IOException("Copied size mismatch for $destination (expected $expectedSize, got $actualSize)")
        }
        Files.delete(source)
    }

    /**
     * Deletes [target] recursively without ever following symbolic links.
     */
    fun deleteRecursivelyNoFollow(target: Path): DeleteSummary {
        if (!existsNoFollow(target)) {
            return DeleteSummary(deletedFiles = 0, deletedBytes = 0L, skippedSymlinks = 0)
        }
        if (Files.isSymbolicLink(target)) {
            return DeleteSummary(deletedFiles = 0, deletedBytes = 0L, skippedSymlinks = 1)
        }
        var deletedFiles = 0
        var deletedBytes = 0L
        var skippedSymlinks = 0

        Files.walkFileTree(
            target,
            emptySet(),
            Int.MAX_VALUE,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isSymbolicLink) {
                        skippedSymlinks++
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isSymbolicLink) {
                        skippedSymlinks++
                        return FileVisitResult.CONTINUE
                    }
                    val size = attrs.size()
                    Files.delete(file)
                    deletedFiles++
                    deletedBytes += size
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    if (exc != null) throw exc
                    try {
                        Files.deleteIfExists(dir)
                    } catch (_: java.nio.file.DirectoryNotEmptyException) {
                        // Intentionally keep parent directories that still hold skipped symlinks.
                    }
                    return FileVisitResult.CONTINUE
                }
            },
        )
        return DeleteSummary(
            deletedFiles = deletedFiles,
            deletedBytes = deletedBytes,
            skippedSymlinks = skippedSymlinks,
        )
    }

    fun existsNoFollow(path: Path): Boolean = Files.exists(path, LinkOption.NOFOLLOW_LINKS)

    fun normalizedKey(path: Path): String = path.toAbsolutePath().normalize().toString()
}
