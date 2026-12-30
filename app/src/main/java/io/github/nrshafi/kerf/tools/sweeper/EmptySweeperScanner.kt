package io.github.nrshafi.kerf.tools.sweeper

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

class EmptySweeperScanner(
    private val isPathExcluded: (Path) -> Boolean = { false },
    private val isPathProtectedForDeletion: (Path) -> Boolean = { false },
) {
    private class DirFrame(
        val path: Path,
        val lastModifiedMillis: Long,
    ) {
        var hasAnyFile: Boolean = false
        var hasNonEmptyChildDir: Boolean = false
        var hasSkippedOrFailed: Boolean = false
        val emptyChildCandidates: MutableList<SweeperCandidate> = mutableListOf()
        var totalNestedEmptyDirs: Int = 0
    }

    suspend fun scan(
        root: Path,
        onProgress: (scannedDirs: Int, scannedFiles: Int) -> Unit = { _, _ -> },
    ): SweeperScanSummary {
        val normRoot = root.toAbsolutePath().normalize()
        if (!Files.exists(normRoot) || !Files.isDirectory(normRoot)) {
            return SweeperScanSummary(emptyList(), skippedCount = 0, scannedDirs = 0, scannedFiles = 0)
        }

        val candidates = mutableListOf<SweeperCandidate>()
        val stack = ArrayDeque<DirFrame>()
        var skippedCount = 0
        var scannedDirs = 0
        var scannedFiles = 0
        var lastProgressEmit = 0L

        val visitor = object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                val normalized = dir.toAbsolutePath().normalize()
                if (normalized != normRoot) {
                    if (attrs.isSymbolicLink || shouldSkipDir(normalized, normRoot)) {
                        skippedCount++
                        stack.lastOrNull()?.hasSkippedOrFailed = true
                        return FileVisitResult.SKIP_SUBTREE
                    }
                }
                scannedDirs++
                stack.addLast(DirFrame(normalized, attrs.lastModifiedTime().toMillis()))
                return FileVisitResult.CONTINUE
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                val parent = stack.lastOrNull()
                if (parent != null) {
                    parent.hasAnyFile = true
                }
                val normalized = file.toAbsolutePath().normalize()
                if (attrs.isSymbolicLink) {
                    skippedCount++
                    parent?.hasSkippedOrFailed = true
                    return FileVisitResult.CONTINUE
                }
                if (isPathExcluded(normalized) || isPathProtectedForDeletion(normalized)) {
                    skippedCount++
                    parent?.hasSkippedOrFailed = true
                    return FileVisitResult.CONTINUE
                }
                scannedFiles++
                val fileName = normalized.fileName?.toString() ?: return FileVisitResult.CONTINUE
                if (attrs.isRegularFile && attrs.size() == 0L && fileName.lowercase() !in preservedMarkerNames) {
                    candidates.add(
                        SweeperCandidate(
                            path = normalized.toString(),
                            name = fileName,
                            parentPath = normalized.parent?.toString().orEmpty(),
                            kind = SweeperItemKind.ZERO_BYTE_FILE,
                            lastModifiedMillis = attrs.lastModifiedTime().toMillis(),
                        ),
                    )
                }
                return FileVisitResult.CONTINUE
            }

            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                skippedCount++
                stack.lastOrNull()?.hasSkippedOrFailed = true
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                val frame = stack.removeLastOrNull() ?: return FileVisitResult.CONTINUE
                if (exc != null) {
                    skippedCount++
                    frame.hasSkippedOrFailed = true
                }
                val isRoot = frame.path == normRoot
                val isProtected = isPathExcluded(frame.path) || isPathProtectedForDeletion(frame.path)
                val isCompletelyEmpty = !isRoot &&
                    !isProtected &&
                    !frame.hasAnyFile &&
                    !frame.hasNonEmptyChildDir &&
                    !frame.hasSkippedOrFailed

                val parent = stack.lastOrNull()
                if (isCompletelyEmpty) {
                    if (parent != null) {
                        parent.totalNestedEmptyDirs += 1 + frame.totalNestedEmptyDirs
                        parent.emptyChildCandidates.add(
                            SweeperCandidate(
                                path = frame.path.toString(),
                                name = frame.path.fileName?.toString() ?: frame.path.toString(),
                                parentPath = frame.path.parent?.toString().orEmpty(),
                                kind = SweeperItemKind.EMPTY_FOLDER,
                                lastModifiedMillis = frame.lastModifiedMillis,
                                nestedEmptyDirCount = frame.totalNestedEmptyDirs,
                            ),
                        )
                    } else {
                        candidates.add(
                            SweeperCandidate(
                                path = frame.path.toString(),
                                name = frame.path.fileName?.toString() ?: frame.path.toString(),
                                parentPath = frame.path.parent?.toString().orEmpty(),
                                kind = SweeperItemKind.EMPTY_FOLDER,
                                lastModifiedMillis = frame.lastModifiedMillis,
                                nestedEmptyDirCount = frame.totalNestedEmptyDirs,
                            ),
                        )
                    }
                } else {
                    // Flush empty subtrees under a non-empty or root directory so only top-most empty subtrees appear.
                    candidates.addAll(frame.emptyChildCandidates)
                    if (parent != null) {
                        parent.hasNonEmptyChildDir = true
                    }
                }
                return FileVisitResult.CONTINUE
            }
        }

        // Check cancellation cooperatively by splitting top-level progress or via wrapping walk.
        // We emit progress periodically after each subtree flush.
        Files.walkFileTree(normRoot, emptySet(), Int.MAX_VALUE, object : SimpleFileVisitor<Path>() {
            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                return visitor.preVisitDirectory(dir, attrs)
            }

            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                return visitor.visitFile(file, attrs)
            }

            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                return visitor.visitFileFailed(file, exc)
            }

            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                val res = visitor.postVisitDirectory(dir, exc)
                val now = System.currentTimeMillis()
                if (now - lastProgressEmit >= 120L) {
                    lastProgressEmit = now
                    onProgress(scannedDirs, scannedFiles)
                }
                return res
            }
        })
        coroutineContext.ensureActive()
        onProgress(scannedDirs, scannedFiles)

        val sorted = candidates.sortedWith(
            compareBy<SweeperCandidate> { it.kind.ordinal }
                .thenByDescending { it.nestedEmptyDirCount }
                .thenBy { it.path.lowercase() },
        )
        return SweeperScanSummary(
            candidates = sorted,
            skippedCount = skippedCount,
            scannedDirs = scannedDirs,
            scannedFiles = scannedFiles,
        )
    }

    private fun shouldSkipDir(dir: Path, root: Path): Boolean {
        val name = dir.fileName?.toString() ?: return false
        if (name == ".KerfTrash") return true
        val rel = try {
            root.relativize(dir).toString().replace('\\', '/')
        } catch (_: IllegalArgumentException) {
            return false
        }
        if (rel == "Android/data" || rel == "Android/obb" ||
            rel.startsWith("Android/data/") || rel.startsWith("Android/obb/")
        ) {
            return true
        }
        return isPathExcluded(dir) || isPathProtectedForDeletion(dir)
    }

    companion object {
        val preservedMarkerNames: Set<String> = setOf(".nomedia", ".keep", ".gitkeep")
    }
}
