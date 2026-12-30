package io.github.nrshafi.kerf.tools.ageradar

import io.github.nrshafi.kerf.core.storage.DefaultFileStatProvider
import io.github.nrshafi.kerf.core.storage.FileStatProvider
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale

class AgeRadarScanner(
    private val fileStatProvider: FileStatProvider = DefaultFileStatProvider.create(),
    private val isPathExcluded: (Path) -> Boolean = { false },
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
    fun scan(
        root: Path,
        minSizeBytes: Long,
        minAgeDays: Int,
        onProgress: (scannedFiles: Int, matchedFiles: Int) -> Unit = { _, _ -> },
    ): AgeRadarScanResult {
        val rootNorm = root.toAbsolutePath().normalize()
        if (!Files.exists(rootNorm) || !Files.isDirectory(rootNorm)) {
            return AgeRadarScanResult(
                items = emptyList(),
                totalBytes = 0L,
                scannedFiles = 0,
                skippedSymlinks = 0,
            )
        }

        val androidData = rootNorm.resolve("Android").resolve("data")
        val androidObb = rootNorm.resolve("Android").resolve("obb")
        val seenKeys = HashSet<Any>()
        val matched = mutableListOf<AgedFileItem>()
        val nowMillis = clockMillis()
        var scannedFiles = 0
        var skippedSymlinks = 0
        var totalBytes = 0L

        Files.walkFileTree(
            rootNorm,
            emptySet(),
            Int.MAX_VALUE,
            object : SimpleFileVisitor<Path>() {
                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (attrs.isSymbolicLink) {
                        skippedSymlinks++
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    val norm = dir.toAbsolutePath().normalize()
                    if (norm == rootNorm) return FileVisitResult.CONTINUE
                    if (norm.fileName?.toString() == ".KerfTrash") {
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    if (norm == androidData || norm == androidObb) {
                        return FileVisitResult.SKIP_SUBTREE
                    }
                    if (isPathExcluded(norm)) {
                        return FileVisitResult.SKIP_SUBTREE
                    }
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

                    scannedFiles++
                    val stat = fileStatProvider.lstat(norm)
                    if (stat != null && stat.isSymbolicLink) {
                        skippedSymlinks++
                        return FileVisitResult.CONTINUE
                    }
                    val identity = stat?.identityKey ?: attrs.fileKey()
                    if (identity != null && !seenKeys.add(identity)) {
                        return FileVisitResult.CONTINUE
                    }

                    val sizeBytes = stat?.apparentSizeBytes ?: attrs.size().coerceAtLeast(0L)
                    val mtimeMillis = attrs.lastModifiedTime().toMillis()
                    val ageDays = ((nowMillis - mtimeMillis).coerceAtLeast(0L)) / MILLIS_PER_DAY
                    if (sizeBytes >= minSizeBytes && ageDays >= minAgeDays) {
                        val fileName = norm.fileName?.toString() ?: norm.toString()
                        val parentPath = norm.parent?.toAbsolutePath()?.normalize()
                        val parentDisplay = if (parentPath != null && parentPath.startsWith(rootNorm)) {
                            val rel = rootNorm.relativize(parentPath).toString().replace('\\', '/')
                            rel.ifEmpty { "/" }
                        } else {
                            parentPath?.toString().orEmpty()
                        }
                        matched.add(
                            AgedFileItem(
                                path = norm.toString(),
                                name = fileName,
                                parentDisplay = parentDisplay,
                                sizeBytes = sizeBytes,
                                lastModifiedMillis = mtimeMillis,
                                ageDays = ageDays,
                                category = classifyCategory(fileName),
                            ),
                        )
                        totalBytes += sizeBytes
                    }
                    if (scannedFiles % 250 == 0) {
                        onProgress(scannedFiles, matched.size)
                    }
                    return FileVisitResult.CONTINUE
                }

                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                    return FileVisitResult.CONTINUE
                }
            },
        )
        onProgress(scannedFiles, matched.size)

        return AgeRadarScanResult(
            items = sortItems(matched, AgeRadarSort.LARGEST),
            totalBytes = totalBytes,
            scannedFiles = scannedFiles,
            skippedSymlinks = skippedSymlinks,
        )
    }

    companion object {
        const val MILLIS_PER_DAY: Long = 86_400_000L

        private val videoExts = setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts", "flv", "wmv")
        private val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "iso", "img")
        private val audioExts = setOf("mp3", "m4a", "flac", "wav", "ogg", "opus", "aac", "wma")
        private val imageExts = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "avif", "gif", "bmp", "raw", "dng", "tiff")
        private val documentExts = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "epub", "odt")

        fun classifyCategory(fileName: String): AgeRadarCategory {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return when {
                ext in videoExts -> AgeRadarCategory.VIDEO
                ext in archiveExts -> AgeRadarCategory.ARCHIVES
                ext in audioExts -> AgeRadarCategory.AUDIO
                ext in imageExts -> AgeRadarCategory.IMAGES
                ext in documentExts -> AgeRadarCategory.DOCUMENTS
                ext == "apk" || ext == "apks" || ext == "xapk" -> AgeRadarCategory.APKS
                else -> AgeRadarCategory.OTHER
            }
        }

        fun sortItems(items: List<AgedFileItem>, sort: AgeRadarSort): List<AgedFileItem> {
            return when (sort) {
                AgeRadarSort.LARGEST -> items.sortedWith(
                    compareByDescending<AgedFileItem> { it.sizeBytes }
                        .thenByDescending { it.ageDays }
                        .thenBy { it.path },
                )
                AgeRadarSort.OLDEST -> items.sortedWith(
                    compareByDescending<AgedFileItem> { it.ageDays }
                        .thenByDescending { it.sizeBytes }
                        .thenBy { it.path },
                )
                AgeRadarSort.IMPACT_SCORE -> items.sortedWith(
                    compareByDescending<AgedFileItem> { item ->
                        item.sizeBytes.toDouble() * (item.ageDays + 1L).toDouble()
                    }.thenBy { it.path },
                )
            }
        }
    }
}
