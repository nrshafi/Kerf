package io.github.nrshafi.kerf.tools.folderdiff

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import kotlin.math.abs

class FolderDiffEngine(
    private val isPathExcluded: (Path) -> Boolean = { false },
) {
    private data class SnapshotFile(
        val path: Path,
        val sizeBytes: Long,
        val lastModifiedMillis: Long,
    )

    private data class WalkResult(
        val files: Map<String, SnapshotFile>,
        val truncated: Boolean,
        val skippedSymlinks: Int,
    )

    fun compare(
        leftRoot: Path,
        rightRoot: Path,
        mode: FolderDiffMode,
        maxFilesPerSide: Int = 20_000,
    ): FolderDiffSummary {
        val leftNorm = leftRoot.toAbsolutePath().normalize()
        val rightNorm = rightRoot.toAbsolutePath().normalize()
        require(leftNorm != rightNorm) { "Choose two different folders to compare" }
        require(Files.exists(leftNorm) && Files.isDirectory(leftNorm)) { "Left folder does not exist" }
        require(Files.exists(rightNorm) && Files.isDirectory(rightNorm)) { "Right folder does not exist" }

        val leftWalk = collectFiles(leftNorm, maxFilesPerSide)
        val rightWalk = collectFiles(rightNorm, maxFilesPerSide)
        val allKeys = (leftWalk.files.keys + rightWalk.files.keys).sorted()

        val entries = ArrayList<FolderDiffEntry>(allKeys.size)
        var added = 0
        var removed = 0
        var modified = 0
        var identical = 0

        for (rel in allKeys) {
            val leftFile = leftWalk.files[rel]
            val rightFile = rightWalk.files[rel]
            when {
                leftFile == null && rightFile != null -> {
                    added++
                    entries.add(
                        FolderDiffEntry(
                            relativePath = rel,
                            status = DiffEntryStatus.ADDED,
                            leftSizeBytes = null,
                            rightSizeBytes = rightFile.sizeBytes,
                            leftModifiedMillis = null,
                            rightModifiedMillis = rightFile.lastModifiedMillis,
                            detail = "Only in right folder",
                        ),
                    )
                }
                leftFile != null && rightFile == null -> {
                    removed++
                    entries.add(
                        FolderDiffEntry(
                            relativePath = rel,
                            status = DiffEntryStatus.REMOVED,
                            leftSizeBytes = leftFile.sizeBytes,
                            rightSizeBytes = null,
                            leftModifiedMillis = leftFile.lastModifiedMillis,
                            rightModifiedMillis = null,
                            detail = "Only in left folder",
                        ),
                    )
                }
                leftFile != null && rightFile != null -> {
                    val (status, detail) = compareMatchingFiles(leftFile, rightFile, mode)
                    when (status) {
                        DiffEntryStatus.MODIFIED -> modified++
                        DiffEntryStatus.IDENTICAL -> identical++
                        else -> Unit
                    }
                    entries.add(
                        FolderDiffEntry(
                            relativePath = rel,
                            status = status,
                            leftSizeBytes = leftFile.sizeBytes,
                            rightSizeBytes = rightFile.sizeBytes,
                            leftModifiedMillis = leftFile.lastModifiedMillis,
                            rightModifiedMillis = rightFile.lastModifiedMillis,
                            detail = detail,
                        ),
                    )
                }
            }
        }

        return FolderDiffSummary(
            entries = entries,
            addedCount = added,
            removedCount = removed,
            modifiedCount = modified,
            identicalCount = identical,
            truncated = leftWalk.truncated || rightWalk.truncated,
            skippedSymlinks = leftWalk.skippedSymlinks + rightWalk.skippedSymlinks,
        )
    }

    private fun compareMatchingFiles(
        left: SnapshotFile,
        right: SnapshotFile,
        mode: FolderDiffMode,
    ): Pair<DiffEntryStatus, String> {
        if (left.sizeBytes != right.sizeBytes) {
            return DiffEntryStatus.MODIFIED to "Size changed"
        }
        return when (mode) {
            FolderDiffMode.DEEP_SHA256 -> {
                val leftHash = sha256(left.path)
                val rightHash = sha256(right.path)
                if (leftHash.contentEquals(rightHash)) {
                    DiffEntryStatus.IDENTICAL to "SHA-256 match"
                } else {
                    DiffEntryStatus.MODIFIED to "Content differs"
                }
            }
            FolderDiffMode.FAST_META -> {
                if (abs(left.lastModifiedMillis - right.lastModifiedMillis) > MTIME_TOLERANCE_MS) {
                    DiffEntryStatus.MODIFIED to "Timestamp changed"
                } else {
                    DiffEntryStatus.IDENTICAL to "Same size & time"
                }
            }
        }
    }

    private fun collectFiles(root: Path, maxFiles: Int): WalkResult {
        val map = LinkedHashMap<String, SnapshotFile>()
        var truncated = false
        var skippedSymlinks = 0

        Files.walkFileTree(
            root,
            emptySet(),
            MAX_DEPTH,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isSymbolicLink) {
                        skippedSymlinks++
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    val norm = dir.toAbsolutePath().normalize()
                    if (norm == root) return FileVisitResult.CONTINUE
                    if (norm.fileName?.toString() == ".KerfTrash") return FileVisitResult.SKIP_SUBTREE
                    if (isPathExcluded(norm)) return FileVisitResult.SKIP_SUBTREE
                    return FileVisitResult.CONTINUE
                }

                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isSymbolicLink) {
                        skippedSymlinks++
                        return FileVisitResult.CONTINUE
                    }
                    if (!attrs.isRegularFile) return FileVisitResult.CONTINUE
                    val norm = file.toAbsolutePath().normalize()
                    if (isPathExcluded(norm)) return FileVisitResult.CONTINUE
                    if (map.size >= maxFiles) {
                        truncated = true
                        return FileVisitResult.TERMINATE
                    }
                    val rel = root.relativize(norm).toString().replace('\\', '/')
                    map[rel] = SnapshotFile(
                        path = norm,
                        sizeBytes = attrs.size().coerceAtLeast(0L),
                        lastModifiedMillis = attrs.lastModifiedTime().toMillis(),
                    )
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    return FileVisitResult.CONTINUE
                }
            },
        )
        return WalkResult(map, truncated, skippedSymlinks)
    }

    private fun sha256(path: Path): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(HASH_BUFFER_BYTES)
        Files.newInputStream(path).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest()
    }

    companion object {
        private const val MAX_DEPTH = 12
        private const val HASH_BUFFER_BYTES = 64 * 1024
        private const val MTIME_TOLERANCE_MS = 2_000L

        fun formatReport(
            leftLabel: String,
            rightLabel: String,
            summary: FolderDiffSummary,
        ): String {
            return buildString {
                appendLine("Kerf Folder Diff Report")
                appendLine("Left:  $leftLabel")
                appendLine("Right: $rightLabel")
                appendLine(
                    "Added: ${summary.addedCount} | Removed: ${summary.removedCount} | Modified: ${summary.modifiedCount} | Identical: ${summary.identicalCount}",
                )
                if (summary.truncated) {
                    appendLine("Note: Scan hit file cap and was truncated.")
                }
                appendLine()
                val changes = summary.entries.filter { it.status != DiffEntryStatus.IDENTICAL }
                if (changes.isEmpty()) {
                    appendLine("No differences found.")
                } else {
                    for (entry in changes) {
                        val symbol = when (entry.status) {
                            DiffEntryStatus.ADDED -> "+"
                            DiffEntryStatus.REMOVED -> "-"
                            DiffEntryStatus.MODIFIED -> "~"
                            DiffEntryStatus.IDENTICAL -> "="
                        }
                        appendLine("$symbol ${entry.relativePath} (${entry.detail})")
                    }
                }
            }.trimEnd()
        }
    }
}
