package io.github.nrshafi.kerf.tools.nomedia

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale

class NoMediaEngine(
    private val isPathExcluded: (Path) -> Boolean = { false },
    private val isPathProtectedForDeletion: (Path) -> Boolean = { false },
) {
    fun isProtectedNoMediaFolder(folder: Path, externalRoot: Path): Boolean {
        val folderNorm = folder.toAbsolutePath().normalize()
        val rootNorm = externalRoot.toAbsolutePath().normalize()
        if (folderNorm == rootNorm) return true

        val trashDir = rootNorm.resolve(".KerfTrash")
        if (folderNorm.startsWith(trashDir)) return true

        val vaultDir = rootNorm.resolve("Documents").resolve("KerfVault")
        if (folderNorm.startsWith(vaultDir)) return true

        val androidData = rootNorm.resolve("Android").resolve("data")
        val androidObb = rootNorm.resolve("Android").resolve("obb")
        if (folderNorm == androidData || folderNorm == androidObb) return true
        if (folderNorm.startsWith(androidData) || folderNorm.startsWith(androidObb)) return true

        if (folderNorm.fileName?.toString() == ".KerfTrash") return true
        return isPathProtectedForDeletion(folderNorm)
    }

    fun scan(
        root: Path,
        maxDepth: Int = 6,
        onProgress: (scannedDirs: Int) -> Unit = {},
    ): List<NoMediaFolderEntry> {
        val rootNorm = root.toAbsolutePath().normalize()
        if (!Files.exists(rootNorm, LinkOption.NOFOLLOW_LINKS) ||
            !Files.isDirectory(rootNorm, LinkOption.NOFOLLOW_LINKS)
        ) {
            return emptyList()
        }

        val androidData = rootNorm.resolve("Android").resolve("data")
        val androidObb = rootNorm.resolve("Android").resolve("obb")
        val entries = mutableListOf<NoMediaFolderEntry>()
        var scannedDirs = 0

        Files.walkFileTree(
            rootNorm,
            emptySet(),
            maxDepth,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isSymbolicLink) return FileVisitResult.SKIP_SUBTREE
                    val norm = dir.toAbsolutePath().normalize()
                    if (norm == rootNorm) return FileVisitResult.CONTINUE
                    if (norm.fileName?.toString() == ".KerfTrash") return FileVisitResult.SKIP_SUBTREE
                    if (norm == androidData || norm == androidObb) return FileVisitResult.SKIP_SUBTREE
                    if (isPathExcluded(norm)) return FileVisitResult.SKIP_SUBTREE

                    scannedDirs++
                    inspectDirectory(norm, rootNorm)?.let { entries.add(it) }
                    if (scannedDirs % 100 == 0) {
                        onProgress(scannedDirs)
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    return FileVisitResult.CONTINUE
                }
            },
        )
        onProgress(scannedDirs)

        return sortEntries(entries)
    }

    fun inspectDirectory(folder: Path, externalRoot: Path): NoMediaFolderEntry? {
        val norm = folder.toAbsolutePath().normalize()
        val rootNorm = externalRoot.toAbsolutePath().normalize()
        if (Files.isSymbolicLink(norm) || !Files.isDirectory(norm, LinkOption.NOFOLLOW_LINKS)) {
            return null
        }
        val noMediaPath = norm.resolve(NOMEDIA_FILE_NAME)
        val hasNoMedia = Files.exists(noMediaPath, LinkOption.NOFOLLOW_LINKS) &&
            !Files.isSymbolicLink(noMediaPath) &&
            Files.isRegularFile(noMediaPath, LinkOption.NOFOLLOW_LINKS)

        var mediaCount = 0
        try {
            Files.newDirectoryStream(norm).use { stream ->
                for (child in stream) {
                    if (Files.isSymbolicLink(child)) continue
                    if (!Files.isRegularFile(child, LinkOption.NOFOLLOW_LINKS)) continue
                    val name = child.fileName?.toString().orEmpty()
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (ext in mediaExtensions) {
                        mediaCount++
                    }
                }
            }
        } catch (_: IOException) {
            return null
        }

        if (!hasNoMedia && mediaCount == 0) return null
        val displayPath = if (norm.startsWith(rootNorm)) {
            rootNorm.relativize(norm).toString().replace('\\', '/').ifEmpty { "/" }
        } else {
            norm.toString()
        }
        return NoMediaFolderEntry(
            folderPath = norm.toString(),
            displayPath = displayPath,
            hasNoMedia = hasNoMedia,
            mediaFileCount = mediaCount,
            isProtectedSystemOrKerf = isProtectedNoMediaFolder(norm, rootNorm),
        )
    }

    fun setHidden(folder: Path, externalRoot: Path, hide: Boolean): NoMediaToggleResult {
        val norm = folder.toAbsolutePath().normalize()
        val rootNorm = externalRoot.toAbsolutePath().normalize()

        if (Files.isSymbolicLink(norm)) {
            return NoMediaToggleResult.Rejected("Refusing to modify symbolic link folder")
        }
        if (!Files.exists(norm, LinkOption.NOFOLLOW_LINKS) ||
            !Files.isDirectory(norm, LinkOption.NOFOLLOW_LINKS)
        ) {
            return NoMediaToggleResult.Rejected("Folder does not exist")
        }
        if (isProtectedNoMediaFolder(norm, rootNorm)) {
            return NoMediaToggleResult.Rejected("This folder is protected and cannot be toggled")
        }
        if (isPathExcluded(norm)) {
            return NoMediaToggleResult.Rejected("Folder is in your Excluded folders list")
        }

        val marker = norm.resolve(NOMEDIA_FILE_NAME)
        return try {
            if (Files.isSymbolicLink(marker)) {
                return NoMediaToggleResult.Rejected("Refusing to touch symbolic link .nomedia file")
            }
            if (hide) {
                if (Files.exists(marker, LinkOption.NOFOLLOW_LINKS)) {
                    if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) {
                        return NoMediaToggleResult.Rejected("A non-file named .nomedia already exists")
                    }
                } else {
                    Files.createFile(marker)
                }
                NoMediaToggleResult.Success(norm.toString(), nowHidden = true)
            } else {
                if (!Files.exists(marker, LinkOption.NOFOLLOW_LINKS)) {
                    return NoMediaToggleResult.Success(norm.toString(), nowHidden = false)
                }
                if (!Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS)) {
                    return NoMediaToggleResult.Rejected("Refusing to delete non-regular .nomedia entry")
                }
                val size = Files.size(marker)
                if (size > MAX_MARKER_FILE_BYTES) {
                    return NoMediaToggleResult.Rejected(".nomedia is larger than $MAX_MARKER_FILE_BYTES bytes; refusing to delete")
                }
                Files.delete(marker)
                NoMediaToggleResult.Success(norm.toString(), nowHidden = false)
            }
        } catch (ex: IOException) {
            NoMediaToggleResult.Error(ex.message ?: "Unable to update .nomedia")
        } catch (ex: SecurityException) {
            NoMediaToggleResult.Error(ex.message ?: "Permission denied updating .nomedia")
        }
    }

    companion object {
        const val NOMEDIA_FILE_NAME = ".nomedia"
        const val MAX_MARKER_FILE_BYTES = 1024L

        private val mediaExtensions = setOf(
            "jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "gif",
            "mp4", "mkv", "mov", "webm", "3gp",
            "mp3", "m4a", "ogg", "opus", "wav", "flac",
        )

        fun sortEntries(entries: List<NoMediaFolderEntry>): List<NoMediaFolderEntry> {
            return entries.sortedWith(
                compareByDescending<NoMediaFolderEntry> { it.hasNoMedia }
                    .thenByDescending { it.mediaFileCount }
                    .thenBy { it.displayPath.lowercase(Locale.ROOT) },
            )
        }
    }
}
