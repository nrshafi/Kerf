package io.github.nrshafi.kerf.tools.treemap

import io.github.nrshafi.kerf.core.storage.DefaultFileStatProvider
import io.github.nrshafi.kerf.core.storage.FileStatProvider
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

data class ScanResult(
    val root: StorageNode,
    val skippedCount: Int,
)

class StorageScanner(
    private val progressIntervalMs: Long = 150L,
    private val rootDisplayName: String = "Internal",
    private val statProvider: FileStatProvider = DefaultFileStatProvider.create(),
) {
    suspend fun scan(
        rootPath: Path,
        onProgress: (ScanProgress) -> Unit = {},
    ): ScanResult {
        val canonicalRoot = rootPath.toAbsolutePath().normalize()
        val visitor = TreeVisitor(
            ctx = coroutineContext,
            canonicalRoot = canonicalRoot,
            rootDisplayName = rootDisplayName,
            progressIntervalMs = progressIntervalMs,
            statProvider = statProvider,
            onProgress = onProgress,
        )
        Files.walkFileTree(canonicalRoot, emptySet(), Int.MAX_VALUE, visitor)
        coroutineContext.ensureActive()

        val rootNode = visitor.finishedRoot ?: StorageNode(
            path = canonicalRoot.toString(),
            name = rootDisplayName,
            sizeBytes = 0L,
            isDirectory = true,
            fileCount = 0,
            lastModifiedMillis = 0L,
            extension = "",
        )
        onProgress(
            ScanProgress(
                scannedFiles = visitor.scannedFiles,
                scannedBytes = visitor.scannedBytes,
                currentDirName = rootNode.name,
                skippedCount = visitor.skippedCount,
            ),
        )
        return ScanResult(root = rootNode, skippedCount = visitor.skippedCount)
    }

    private class TreeVisitor(
        private val ctx: CoroutineContext,
        private val canonicalRoot: Path,
        private val rootDisplayName: String,
        private val progressIntervalMs: Long,
        private val statProvider: FileStatProvider,
        private val onProgress: (ScanProgress) -> Unit,
    ) : SimpleFileVisitor<Path>() {
        private val stack = ArrayDeque<DirBuilder>()
        private val seenFileKeys = HashSet<Any>()
        private var entriesSinceCheck = 0
        private var lastEmitMillis = 0L

        var finishedRoot: StorageNode? = null
        var scannedFiles: Int = 0
        var scannedBytes: Long = 0L
        var skippedCount: Int = 0

        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            checkActive()
            val stat = statProvider.lstat(dir)
            if (attrs.isSymbolicLink || stat?.isSymbolicLink == true) {
                skippedCount++
                return FileVisitResult.SKIP_SUBTREE
            }
            val name = if (dir == canonicalRoot) {
                rootDisplayName
            } else {
                dir.fileName?.toString().orEmpty()
            }
            stack.addLast(
                DirBuilder(
                    path = dir.toString(),
                    name = name,
                    lastModifiedMillis = stat?.lastModifiedMillis ?: attrs.lastModifiedTime().toMillis(),
                ),
            )
            return FileVisitResult.CONTINUE
        }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            checkActive()
            val stat = statProvider.lstat(file)
            if (attrs.isSymbolicLink || stat?.isSymbolicLink == true) {
                skippedCount++
                return FileVisitResult.CONTINUE
            }
            val isRegular = stat?.isRegularFile ?: attrs.isRegularFile
            if (!isRegular) {
                return FileVisitResult.CONTINUE
            }
            val identityKey = stat?.identityKey ?: attrs.fileKey()
            if (identityKey != null && !seenFileKeys.add(identityKey)) {
                skippedCount++
                return FileVisitResult.CONTINUE
            }
            val size = (stat?.diskUsageBytes ?: attrs.size()).coerceAtLeast(0L)
            val name = file.fileName?.toString().orEmpty()
            val node = StorageNode(
                path = file.toString(),
                name = name,
                sizeBytes = size,
                isDirectory = false,
                fileCount = 1,
                lastModifiedMillis = stat?.lastModifiedMillis ?: attrs.lastModifiedTime().toMillis(),
                extension = name.substringAfterLast('.', "").lowercase(),
            )
            stack.lastOrNull()?.addChild(node)
            scannedFiles++
            scannedBytes += size

            val now = System.currentTimeMillis()
            if (now - lastEmitMillis >= progressIntervalMs) {
                lastEmitMillis = now
                onProgress(
                    ScanProgress(
                        scannedFiles = scannedFiles,
                        scannedBytes = scannedBytes,
                        currentDirName = stack.lastOrNull()?.name.orEmpty(),
                        skippedCount = skippedCount,
                    ),
                )
            }
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
            checkActive()
            skippedCount++
            return FileVisitResult.CONTINUE
        }

        override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
            if (exc != null) {
                skippedCount++
            }
            val current = stack.removeLastOrNull() ?: return FileVisitResult.CONTINUE
            val built = current.build()
            val parent = stack.lastOrNull()
            if (parent != null) {
                parent.addChild(built)
            } else {
                finishedRoot = built
            }
            return FileVisitResult.CONTINUE
        }

        private fun checkActive() {
            entriesSinceCheck++
            if (entriesSinceCheck >= 250) {
                entriesSinceCheck = 0
                ctx.ensureActive()
            }
        }
    }

    private class DirBuilder(
        val path: String,
        val name: String,
        val lastModifiedMillis: Long,
    ) {
        private val children = mutableListOf<StorageNode>()
        private var sizeBytes = 0L
        private var fileCount = 0

        fun addChild(node: StorageNode) {
            children.add(node)
            sizeBytes += node.sizeBytes
            fileCount += node.fileCount
        }

        fun build(): StorageNode = StorageNode(
            path = path,
            name = name,
            sizeBytes = sizeBytes,
            isDirectory = true,
            fileCount = fileCount,
            lastModifiedMillis = lastModifiedMillis,
            extension = "",
            children = children.sortedByDescending { it.sizeBytes },
        )
    }

    companion object {
        /**
         * Prunes [deletedPath] from the in-memory [root] tree and recalculates ancestor sizes and counts.
         */
        fun pruneNode(root: StorageNode, deletedPath: String): StorageNode {
            if (!root.isDirectory || root.children.isEmpty()) return root
            val updatedChildren = root.children.mapNotNull { child ->
                when {
                    child.path == deletedPath -> null
                    child.isDirectory && deletedPath.startsWith(child.path + "/") -> pruneNode(child, deletedPath)
                    else -> child
                }
            }
            if (updatedChildren.size == root.children.size &&
                updatedChildren.indices.all { updatedChildren[it] === root.children[it] }
            ) {
                return root
            }
            return root.copy(
                sizeBytes = updatedChildren.sumOf { it.sizeBytes },
                fileCount = updatedChildren.sumOf { it.fileCount },
                children = updatedChildren.sortedByDescending { it.sizeBytes },
            )
        }

        fun findNodeByPath(root: StorageNode, path: String): StorageNode? {
            if (root.path == path) return root
            if (!root.isDirectory) return null
            for (child in root.children) {
                if (child.path == path) return child
                if (child.isDirectory && path.startsWith(child.path + "/")) {
                    findNodeByPath(child, path)?.let { return it }
                }
            }
            return null
        }
    }
}
