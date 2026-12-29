package io.github.nrshafi.kerf.core.shizuku

import io.github.nrshafi.kerf.core.storage.SafeFileOps
import io.github.nrshafi.kerf.core.storage.TrashManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

@Serializable
enum class LeftoverScope(val label: String) {
    ANDROID_DATA("Android/data"),
    ANDROID_OBB("Android/obb"),
    ANDROID_MEDIA("Android/media"),
    TOP_LEVEL("Top-level folder"),
}

@Serializable
enum class MatchConfidence(val label: String) {
    HIGH("Uninstalled package"),
    UNCERTAIN("Uncertain match"),
}

@Serializable
data class LeftoverFolderRecord(
    val path: String,
    val folderName: String,
    val scope: LeftoverScope,
    val matchedPackage: String? = null,
    val confidence: MatchConfidence,
    val sizeBytes: Long,
    val fileCount: Int,
    val requiresShizuku: Boolean,
    val reason: String,
)

@Serializable
data class BlockedScanPath(
    val path: String,
    val reason: String,
)

@Serializable
data class LeftoverScanPayload(
    val items: List<LeftoverFolderRecord> = emptyList(),
    val blockedPaths: List<BlockedScanPath> = emptyList(),
)

/**
 * Pure Kotlin scanner for uninstalled-app leftover folders across Android/data, Android/obb,
 * Android/media, and top-level storage directories. Never follows symlinks and never auto-selects.
 */
object LeftoverFolderScanner {
    private val json = Json { ignoreUnknownKeys = true }

    private val protectedTopLevelFolders: Set<String> = setOf(
        "android", "dcim", "pictures", "movies", "music", "download", "downloads",
        "documents", "alarms", "audiobooks", "notifications", "podcasts", "recordings",
        "ringtones", "fonts", "whatsapp", "whatsapp business", "telegram", "signal",
        "backups", "backup", "books", TrashManager.TRASH_DIR_NAME.lowercase(),
    )

    private val knownTopLevelAppHeuristics: Map<String, Set<String>> = mapOf(
        "tencent" to setOf("com.tencent.mm", "com.tencent.mobileqq", "com.tencent.ig", "com.pubg.imobile"),
        "mivideoglobal" to setOf("com.miui.videoplayer"),
        "ucdownloads" to setOf("com.UCMobile.intl", "com.uc.browser.en"),
        "shareit" to setOf("com.lenovo.anyshare.gps"),
        "xender" to setOf("cn.xender"),
        "camscanner" to setOf("com.intsig.camscanner"),
        "wps office" to setOf("cn.wps.moffice_eng"),
        "capcut" to setOf("com.lemon.lvoverseas"),
        "kinemaster" to setOf("com.nexstreaming.app.kinemasterfree"),
        "inshot" to setOf("com.camerasideas.instashot"),
    )

    fun scanAndroidSubdirs(
        storageRoot: Path,
        installedPackages: Set<String>,
        scopes: List<LeftoverScope> = listOf(
            LeftoverScope.ANDROID_DATA,
            LeftoverScope.ANDROID_OBB,
            LeftoverScope.ANDROID_MEDIA,
        ),
        viaShizuku: Boolean,
        isPathExcluded: (Path) -> Boolean = { false },
    ): LeftoverScanPayload {
        val normRoot = storageRoot.toAbsolutePath().normalize()
        val items = mutableListOf<LeftoverFolderRecord>()
        val blocked = mutableListOf<BlockedScanPath>()

        for (scope in scopes) {
            val scopeDir = resolveScopeDir(normRoot, scope) ?: continue
            if (!SafeFileOps.existsNoFollow(scopeDir) || Files.isSymbolicLink(scopeDir)) continue

            val children = try {
                Files.newDirectoryStream(scopeDir).use { stream ->
                    val list = mutableListOf<Path>()
                    for (entry in stream) {
                        list.add(entry)
                    }
                    list
                }
            } catch (_: IOException) {
                blocked.add(
                    BlockedScanPath(
                        path = scopeDir.toString(),
                        reason = "Blocked by Android — authorize Shizuku to inspect or skip",
                    ),
                )
                continue
            } catch (_: SecurityException) {
                blocked.add(
                    BlockedScanPath(
                        path = scopeDir.toString(),
                        reason = "Blocked by Android — authorize Shizuku to inspect or skip",
                    ),
                )
                continue
            }

            for (child in children) {
                if (Files.isSymbolicLink(child)) continue
                if (!Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) continue
                val normChild = child.toAbsolutePath().normalize()
                if (isPathExcluded(normChild) || TrashManager.isInsideTrash(normChild)) continue

                val pkgName = normChild.fileName?.toString().orEmpty()
                if (!looksLikePackageName(pkgName)) continue
                if (pkgName in installedPackages) continue

                val (sizeBytes, fileCount) = measureDirectoryNoFollow(normChild)
                items.add(
                    LeftoverFolderRecord(
                        path = normChild.toString(),
                        folderName = pkgName,
                        scope = scope,
                        matchedPackage = pkgName,
                        confidence = MatchConfidence.HIGH,
                        sizeBytes = sizeBytes,
                        fileCount = fileCount,
                        requiresShizuku = viaShizuku,
                        reason = "No installed app matches $pkgName",
                    ),
                )
            }
        }
        return LeftoverScanPayload(
            items = items.sortedByDescending { it.sizeBytes },
            blockedPaths = blocked,
        )
    }

    fun scanTopLevelLeftovers(
        storageRoot: Path,
        installedPackages: Set<String>,
        isPathExcluded: (Path) -> Boolean = { false },
    ): LeftoverScanPayload {
        val normRoot = storageRoot.toAbsolutePath().normalize()
        if (!Files.isDirectory(normRoot, LinkOption.NOFOLLOW_LINKS)) {
            return LeftoverScanPayload()
        }
        val children = try {
            Files.newDirectoryStream(normRoot).use { stream ->
                val list = mutableListOf<Path>()
                for (entry in stream) {
                    list.add(entry)
                }
                list
            }
        } catch (_: IOException) {
            return LeftoverScanPayload(
                blockedPaths = listOf(
                    BlockedScanPath(
                        path = normRoot.toString(),
                        reason = "All files access required to inspect top-level folders",
                    ),
                ),
            )
        } catch (_: SecurityException) {
            return LeftoverScanPayload(
                blockedPaths = listOf(
                    BlockedScanPath(
                        path = normRoot.toString(),
                        reason = "Permission denied for top-level storage folder",
                    ),
                ),
            )
        }

        val items = mutableListOf<LeftoverFolderRecord>()
        for (child in children) {
            if (Files.isSymbolicLink(child)) continue
            if (!Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) continue
            val normChild = child.toAbsolutePath().normalize()
            if (isPathExcluded(normChild) || TrashManager.isInsideTrash(normChild)) continue

            val name = normChild.fileName?.toString().orEmpty()
            val lower = name.lowercase()
            if (name.isBlank() || name.startsWith(".") || lower in protectedTopLevelFolders) continue

            val matchedPkg: String?
            val reason: String
            if (looksLikePackageName(name) && name !in installedPackages) {
                matchedPkg = name
                reason = "Uncertain top-level match — package $name is not installed; review contents before deleting"
            } else {
                val heuristicPkgs = knownTopLevelAppHeuristics[lower]
                if (heuristicPkgs != null && heuristicPkgs.none { it in installedPackages }) {
                    matchedPkg = heuristicPkgs.first()
                    reason = "Uncertain top-level match — known app folder; review contents before deleting"
                } else {
                    continue
                }
            }

            val (sizeBytes, fileCount) = measureDirectoryNoFollow(normChild)
            items.add(
                LeftoverFolderRecord(
                    path = normChild.toString(),
                    folderName = name,
                    scope = LeftoverScope.TOP_LEVEL,
                    matchedPackage = matchedPkg,
                    confidence = MatchConfidence.UNCERTAIN,
                    sizeBytes = sizeBytes,
                    fileCount = fileCount,
                    requiresShizuku = false,
                    reason = reason,
                ),
            )
        }
        return LeftoverScanPayload(
            items = items.sortedByDescending { it.sizeBytes },
        )
    }

    /**
     * Strictly deletes validated uninstalled-app directories directly inside Android/data, Android/obb,
     * or Android/media without following symlinks. Rejects arbitrary or traversal paths.
     */
    fun deleteValidatedShizukuLeftovers(storageRoot: Path, paths: List<String>): Long {
        val normRoot = storageRoot.toAbsolutePath().normalize()
        val allowedScopeDirs = listOf(
            LeftoverScope.ANDROID_DATA,
            LeftoverScope.ANDROID_OBB,
            LeftoverScope.ANDROID_MEDIA,
        ).mapNotNull { resolveScopeDir(normRoot, it) }.toSet()

        var freedBytes = 0L
        for (raw in paths.distinct()) {
            val candidate = try {
                Paths.get(raw).toAbsolutePath().normalize()
            } catch (_: Exception) {
                continue
            }
            val parent = candidate.parent ?: continue
            if (parent !in allowedScopeDirs) continue
            val folderName = candidate.fileName?.toString().orEmpty()
            if (!looksLikePackageName(folderName)) continue
            if (Files.isSymbolicLink(candidate)) continue
            if (!Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)) continue
            try {
                val summary = SafeFileOps.deleteRecursivelyNoFollow(candidate)
                freedBytes += summary.deletedBytes
            } catch (_: IOException) {
                // Skip paths that fail to delete.
            } catch (_: SecurityException) {
                // Skip protected paths.
            }
        }
        return freedBytes
    }

    fun resolveScopeDir(storageRoot: Path, scope: LeftoverScope): Path? = when (scope) {
        LeftoverScope.ANDROID_DATA -> storageRoot.resolve("Android").resolve("data").toAbsolutePath().normalize()
        LeftoverScope.ANDROID_OBB -> storageRoot.resolve("Android").resolve("obb").toAbsolutePath().normalize()
        LeftoverScope.ANDROID_MEDIA -> storageRoot.resolve("Android").resolve("media").toAbsolutePath().normalize()
        LeftoverScope.TOP_LEVEL -> null
    }

    fun looksLikePackageName(name: String): Boolean {
        return name.contains('.') && PublicCachePathValidator.isValidPackageName(name)
    }

    private fun measureDirectoryNoFollow(dir: Path): Pair<Long, Int> {
        var bytes = 0L
        var files = 0
        try {
            Files.walkFileTree(
                dir,
                emptySet(),
                Int.MAX_VALUE,
                object : SimpleFileVisitor<Path>() {
                    override fun preVisitDirectory(sub: Path, attrs: BasicFileAttributes): FileVisitResult =
                        if (attrs.isSymbolicLink) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE

                    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                        if (!attrs.isSymbolicLink && attrs.isRegularFile) {
                            bytes += attrs.size().coerceAtLeast(0L)
                            files++
                        }
                        return FileVisitResult.CONTINUE
                    }

                    override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult =
                        FileVisitResult.CONTINUE
                },
            )
        } catch (_: IOException) {
            // Best-effort sizing for partially readable directories.
        } catch (_: SecurityException) {
            // Best-effort sizing for partially readable directories.
        }
        return bytes to files
    }

    fun encodePayload(payload: LeftoverScanPayload): String = json.encodeToString(payload)

    fun decodePayload(rawJson: String?): LeftoverScanPayload {
        if (rawJson.isNullOrBlank()) return LeftoverScanPayload()
        return try {
            json.decodeFromString<LeftoverScanPayload>(rawJson)
        } catch (_: Exception) {
            LeftoverScanPayload()
        }
    }
}
