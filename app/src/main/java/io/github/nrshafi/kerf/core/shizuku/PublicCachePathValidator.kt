package io.github.nrshafi.kerf.core.shizuku

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

@Serializable
data class PublicAppCacheRecord(
    val packageName: String,
    val cacheBytes: Long,
    val fileCount: Int,
)

/**
 * Pure Kotlin validation, JSON codec, and symlink-safe scan/clean engine for
 * /storage/emulated/0/Android/data/<pkg>/cache directories.
 */
object PublicCachePathValidator {
    private val packageRegex = Regex("^[a-zA-Z0-9._]+$")
    private val json = Json { ignoreUnknownKeys = true }

    fun isValidPackageName(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        if (!packageRegex.matches(packageName)) return false
        if (packageName.startsWith('.') || packageName.endsWith('.')) return false
        if (packageName.contains("..")) return false
        return true
    }

    private val cacheSubdirNames = listOf("cache", "code_cache")

    fun resolveSafeCacheDir(androidDataRoot: Path, packageName: String): Path? {
        if (!isValidPackageName(packageName)) return null
        val rootNorm = androidDataRoot.toAbsolutePath().normalize()
        val pkgDir = rootNorm.resolve(packageName).normalize()
        if (pkgDir.parent != rootNorm) return null
        if (Files.isSymbolicLink(pkgDir)) return null
        val cacheDir = pkgDir.resolve("cache").normalize()
        if (cacheDir.parent != pkgDir) return null
        if (Files.isSymbolicLink(cacheDir)) return null
        return cacheDir
    }

    fun resolveSafeCacheDirs(androidDataRoot: Path, packageName: String): List<Path> {
        if (!isValidPackageName(packageName)) return emptyList()
        val rootNorm = androidDataRoot.toAbsolutePath().normalize()
        val pkgDir = rootNorm.resolve(packageName).normalize()
        if (pkgDir.parent != rootNorm) return emptyList()
        if (Files.isSymbolicLink(pkgDir)) return emptyList()
        return cacheSubdirNames.mapNotNull { sub ->
            val dir = pkgDir.resolve(sub).normalize()
            if (dir.parent == pkgDir && !Files.isSymbolicLink(dir)) dir else null
        }
    }

    fun scanCachesUnder(androidDataRoot: Path): List<PublicAppCacheRecord> {
        val rootNorm = androidDataRoot.toAbsolutePath().normalize()
        if (!Files.isDirectory(rootNorm, LinkOption.NOFOLLOW_LINKS)) {
            return emptyList()
        }
        val pkgDirs = try {
            Files.newDirectoryStream(rootNorm).use { it.toList() }
        } catch (_: IOException) {
            return emptyList()
        } catch (_: SecurityException) {
            return emptyList()
        }

        val records = mutableListOf<PublicAppCacheRecord>()
        for (pkgDir in pkgDirs) {
            val pkgName = pkgDir.fileName?.toString() ?: continue
            val cacheDirs = resolveSafeCacheDirs(rootNorm, pkgName)
            if (cacheDirs.isEmpty()) continue

            var totalBytes = 0L
            var fileCount = 0
            for (cacheDir in cacheDirs) {
                if (!Files.isDirectory(cacheDir, LinkOption.NOFOLLOW_LINKS)) continue
                try {
                    Files.walkFileTree(
                        cacheDir,
                        emptySet(),
                        Int.MAX_VALUE,
                        object : SimpleFileVisitor<Path>() {
                            override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                                return if (attrs.isSymbolicLink) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE
                            }

                            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                                if (attrs.isSymbolicLink || !attrs.isRegularFile) {
                                    return FileVisitResult.CONTINUE
                                }
                                totalBytes += attrs.size().coerceAtLeast(0L)
                                fileCount++
                                return FileVisitResult.CONTINUE
                            }

                            override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                                return FileVisitResult.CONTINUE
                            }
                        },
                    )
                } catch (_: IOException) {
                    continue
                } catch (_: SecurityException) {
                    continue
                }
            }

            if (totalBytes > 0L) {
                records.add(
                    PublicAppCacheRecord(
                        packageName = pkgName,
                        cacheBytes = totalBytes,
                        fileCount = fileCount,
                    ),
                )
            }
        }
        return records.sortedByDescending { it.cacheBytes }
    }

    /**
     * Deletes ONLY contents inside <androidDataRoot>/<pkg>/cache and code_cache, preserving the
     * cache directories themselves and never touching sibling directories (such as files/) or symlinks.
     */
    fun deleteCacheContents(androidDataRoot: Path, packageNames: List<String>): Long {
        val rootNorm = androidDataRoot.toAbsolutePath().normalize()
        var reclaimedBytes = 0L

        for (pkgName in packageNames.distinct()) {
            val cacheDirs = resolveSafeCacheDirs(rootNorm, pkgName)
            for (cacheDir in cacheDirs) {
                if (!Files.isDirectory(cacheDir, LinkOption.NOFOLLOW_LINKS)) continue

                val children = try {
                    Files.newDirectoryStream(cacheDir).use { it.toList() }
                } catch (_: IOException) {
                    continue
                } catch (_: SecurityException) {
                    continue
                }

                for (child in children) {
                    if (Files.isSymbolicLink(child)) continue
                    try {
                        Files.walkFileTree(
                            child,
                            emptySet(),
                            Int.MAX_VALUE,
                            object : SimpleFileVisitor<Path>() {
                                override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                                    return if (attrs.isSymbolicLink) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE
                                }

                                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                                    if (attrs.isSymbolicLink) return FileVisitResult.CONTINUE
                                    val size = attrs.size().coerceAtLeast(0L)
                                    if (Files.deleteIfExists(file)) {
                                        reclaimedBytes += size
                                    }
                                    return FileVisitResult.CONTINUE
                                }

                                override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                                    return FileVisitResult.CONTINUE
                                }

                                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                                    if (exc == null && dir != cacheDir) {
                                        try {
                                            Files.deleteIfExists(dir)
                                        } catch (_: IOException) {
                                            // Keep non-empty directory if it held a skipped symlink.
                                        }
                                    }
                                    return FileVisitResult.CONTINUE
                                }
                            },
                        )
                    } catch (_: IOException) {
                        // Continue cleaning remaining entries safely.
                    } catch (_: SecurityException) {
                        // Continue cleaning remaining entries safely.
                    }
                }
            }
        }
        return reclaimedBytes
    }

    fun encodeRecords(records: List<PublicAppCacheRecord>): String {
        return json.encodeToString(records.sortedByDescending { it.cacheBytes })
    }

    fun decodeRecords(rawJson: String?): List<PublicAppCacheRecord> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString<List<PublicAppCacheRecord>>(rawJson)
                .filter { isValidPackageName(it.packageName) && it.cacheBytes > 0L }
                .sortedByDescending { it.cacheBytes }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
