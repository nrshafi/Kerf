package io.github.nrshafi.kerf.tools.neardupes

import android.graphics.ImageDecoder
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale

data class NearDuplicateScanOutput(
    val photos: List<HashedPhoto>,
    val truncated: Boolean,
    val skippedSymlinks: Int,
)

class NearDuplicateScanner(
    private val isPathExcluded: (Path) -> Boolean = { false },
) {
    fun scan(
        externalRoot: Path,
        roots: List<Path>,
        maxImages: Int = 3_000,
        onProgress: (hashed: Int, totalDiscovered: Int) -> Unit = { _, _ -> },
    ): NearDuplicateScanOutput {
        val rootNorm = externalRoot.toAbsolutePath().normalize()
        val discovered = mutableListOf<Pair<Path, BasicFileAttributes>>()
        var truncated = false
        var skippedSymlinks = 0

        for (rawRoot in roots) {
            val target = rawRoot.toAbsolutePath().normalize()
            if (!Files.exists(target) || !Files.isDirectory(target)) continue
            try {
                Files.walkFileTree(
                    target,
                    emptySet(),
                    MAX_DEPTH,
                    object : SimpleFileVisitor<Path>() {
                        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (attrs.isSymbolicLink) {
                                skippedSymlinks++
                                return FileVisitResult.SKIP_SUBTREE
                            }
                            val norm = dir.toAbsolutePath().normalize()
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
                            val name = norm.fileName?.toString().orEmpty()
                            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                            if (ext !in imageExtensions) return FileVisitResult.CONTINUE
                            if (discovered.size >= maxImages) {
                                truncated = true
                                return FileVisitResult.TERMINATE
                            }
                            discovered.add(norm to attrs)
                            return FileVisitResult.CONTINUE
                        }

                        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                            return FileVisitResult.CONTINUE
                        }
                    },
                )
            } catch (_: IOException) {
                // Skip unreadable folders gracefully.
            }
            if (truncated) break
        }

        val uniqueDiscovered = discovered.distinctBy { it.first.toString() }
        val hashed = ArrayList<HashedPhoto>(uniqueDiscovered.size)
        val pixels = IntArray(DHashEngine.REQUIRED_SAMPLES)

        for ((index, pair) in uniqueDiscovered.withIndex()) {
            val (path, attrs) = pair
            val hashAndSize = computeFileDHash(path, pixels)
            if (hashAndSize != null) {
                val (dHash, origW, origH) = hashAndSize
                val parentNorm = path.parent?.toAbsolutePath()?.normalize()
                val parentDisplay = if (parentNorm != null && parentNorm.startsWith(rootNorm)) {
                    rootNorm.relativize(parentNorm).toString().replace('\\', '/').ifEmpty { "/" }
                } else {
                    parentNorm?.toString().orEmpty()
                }
                hashed.add(
                    HashedPhoto(
                        path = path.toString(),
                        name = path.fileName?.toString() ?: path.toString(),
                        parentDisplay = parentDisplay,
                        sizeBytes = attrs.size().coerceAtLeast(0L),
                        lastModifiedMillis = attrs.lastModifiedTime().toMillis(),
                        width = origW,
                        height = origH,
                        dHash = dHash,
                    ),
                )
            }
            if ((index + 1) % 20 == 0 || index == uniqueDiscovered.lastIndex) {
                onProgress(index + 1, uniqueDiscovered.size)
            }
        }

        return NearDuplicateScanOutput(
            photos = hashed,
            truncated = truncated,
            skippedSymlinks = skippedSymlinks,
        )
    }

    private fun computeFileDHash(path: Path, pixelsOut: IntArray): Triple<Long, Int, Int>? {
        return try {
            val source = ImageDecoder.createSource(path.toFile())
            var origW = 0
            var origH = 0
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                origW = info.size.width
                origH = info.size.height
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(DHashEngine.GRID_WIDTH, DHashEngine.GRID_HEIGHT)
            }
            try {
                if (bitmap.width != DHashEngine.GRID_WIDTH || bitmap.height != DHashEngine.GRID_HEIGHT) {
                    return null
                }
                bitmap.getPixels(
                    pixelsOut,
                    0,
                    DHashEngine.GRID_WIDTH,
                    0,
                    0,
                    DHashEngine.GRID_WIDTH,
                    DHashEngine.GRID_HEIGHT,
                )
                Triple(DHashEngine.computeDHashFromArgb9x8(pixelsOut), origW, origH)
            } finally {
                bitmap.recycle()
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val MAX_DEPTH = 6
        private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif")
    }
}
