package io.github.nrshafi.kerf.tools.swipe

import io.github.nrshafi.kerf.core.storage.DefaultFileStatProvider
import io.github.nrshafi.kerf.core.storage.FileStatProvider
import io.github.nrshafi.kerf.core.storage.TrashManager
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlin.coroutines.coroutineContext

class SwipePhotoScanner(
    private val statProvider: FileStatProvider = DefaultFileStatProvider.create(),
    private val isPathExcluded: (Path) -> Boolean = { false },
) {
    suspend fun scan(
        storageRoot: Path,
        preset: SwipePhotoPreset,
        customRelativeOrAbsolutePath: String = "",
    ): List<SwipePhotoItem> {
        val normRoot = storageRoot.toAbsolutePath().normalize()
        val roots = resolvePresetDirectories(normRoot, preset, customRelativeOrAbsolutePath)
        val seenIdentity = HashSet<Any>()
        val items = mutableListOf<SwipePhotoItem>()
        val ctx = coroutineContext
        var entriesSinceCheck = 0

        for (dir in roots) {
            ctx.ensureActive()
            if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(dir)) continue
            if (TrashManager.isInsideTrash(dir) || isPathExcluded(dir)) continue

            Files.walkFileTree(
                dir,
                emptySet(),
                Int.MAX_VALUE,
                object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(subDir: Path, attrs: BasicFileAttributes): FileVisitResult {
                        entriesSinceCheck++
                        if (entriesSinceCheck >= 150) {
                            entriesSinceCheck = 0
                            ctx.ensureActive()
                        }
                        val stat = statProvider.lstat(subDir)
                        if (attrs.isSymbolicLink || stat?.isSymbolicLink == true) {
                            return FileVisitResult.SKIP_SUBTREE
                        }
                        if (TrashManager.isInsideTrash(subDir) || isPathExcluded(subDir)) {
                            return FileVisitResult.SKIP_SUBTREE
                        }
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                        entriesSinceCheck++
                        if (entriesSinceCheck >= 150) {
                            entriesSinceCheck = 0
                            ctx.ensureActive()
                        }
                        val stat = statProvider.lstat(file)
                        if (attrs.isSymbolicLink || stat?.isSymbolicLink == true) {
                            return FileVisitResult.CONTINUE
                        }
                        val isRegular = stat?.isRegularFile ?: attrs.isRegularFile
                        if (!isRegular) return FileVisitResult.CONTINUE
                        if (TrashManager.isInsideTrash(file) || isPathExcluded(file)) {
                            return FileVisitResult.CONTINUE
                        }
                        val name = file.fileName?.toString().orEmpty()
                        if (name.equals(TrashManager.NOMEDIA_FILE, ignoreCase = true) || name.startsWith(".")) {
                            return FileVisitResult.CONTINUE
                        }
                        val ext = name.substringAfterLast('.', "").lowercase()
                        if (ext !in IMAGE_EXTENSIONS) {
                            return FileVisitResult.CONTINUE
                        }
                        val key = stat?.identityKey ?: attrs.fileKey()
                        if (key != null && !seenIdentity.add(key)) {
                            return FileVisitResult.CONTINUE
                        }
                        val normFile = file.toAbsolutePath().normalize()
                        items.add(
                            SwipePhotoItem(
                                path = normFile.toString(),
                                name = name,
                                parentPath = normFile.parent?.toString().orEmpty(),
                                sizeBytes = (stat?.diskUsageBytes ?: attrs.size()).coerceAtLeast(0L),
                                lastModifiedMillis = stat?.lastModifiedMillis ?: attrs.lastModifiedTime().toMillis(),
                            ),
                        )
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                        FileVisitResult.CONTINUE
                },
            )
        }
        return items.sortedWith(
            compareByDescending<SwipePhotoItem>({ it.lastModifiedMillis }).thenBy { it.path },
        )
    }

    fun resolvePresetDirectories(
        storageRoot: Path,
        preset: SwipePhotoPreset,
        customPath: String,
    ): List<Path> = when (preset) {
        SwipePhotoPreset.CAMERA -> listOf(storageRoot.resolve("DCIM").resolve("Camera"))
        SwipePhotoPreset.SCREENSHOTS -> listOf(storageRoot.resolve("Pictures").resolve("Screenshots"))
        SwipePhotoPreset.DOWNLOADS -> listOf(storageRoot.resolve("Download"))
        SwipePhotoPreset.ALL_PHOTOS -> listOf(
            storageRoot.resolve("DCIM"),
            storageRoot.resolve("Pictures"),
        )
        SwipePhotoPreset.CUSTOM -> {
            val trimmed = customPath.trim()
            if (trimmed.isEmpty() || trimmed.contains("..")) {
                emptyList()
            } else {
                val candidate = if (trimmed.startsWith('/')) {
                    storageRoot.fileSystem.getPath(trimmed)
                } else {
                    storageRoot.resolve(trimmed.trimStart('/'))
                }.toAbsolutePath().normalize()
                if (candidate.startsWith(storageRoot) && candidate != storageRoot) {
                    listOf(candidate)
                } else {
                    emptyList()
                }
            }
        }
    }

    companion object {
        val IMAGE_EXTENSIONS: Set<String> = setOf(
            "jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "avif",
        )
    }
}
