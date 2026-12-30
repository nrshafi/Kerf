package io.github.nrshafi.kerf.tools.apks

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

class ApkScanner(
    private val isPathExcluded: (Path) -> Boolean = { false },
) {
    fun discoverApkPaths(roots: List<Path>): List<Path> {
        val found = mutableListOf<Path>()
        for (rawRoot in roots) {
            val root = rawRoot.toAbsolutePath().normalize()
            if (!Files.exists(root) || !Files.isDirectory(root)) continue
            try {
                Files.walkFileTree(
                    root,
                    emptySet(),
                    6,
                    object : SimpleFileVisitor<Path>() {
                        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                            val norm = dir.toAbsolutePath().normalize()
                            if (attrs.isSymbolicLink) return FileVisitResult.SKIP_SUBTREE
                            val name = norm.fileName?.toString().orEmpty()
                            if (name == ".KerfTrash") return FileVisitResult.SKIP_SUBTREE
                            if (isPathExcluded(norm)) return FileVisitResult.SKIP_SUBTREE
                            return FileVisitResult.CONTINUE
                        }

                        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (attrs.isSymbolicLink || !attrs.isRegularFile) return FileVisitResult.CONTINUE
                            val norm = file.toAbsolutePath().normalize()
                            if (isPathExcluded(norm)) return FileVisitResult.CONTINUE
                            val name = norm.fileName?.toString().orEmpty()
                            if (name.endsWith(".apk", ignoreCase = true)) {
                                found.add(norm)
                            }
                            return FileVisitResult.CONTINUE
                        }

                        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
                            return FileVisitResult.CONTINUE
                        }
                    },
                )
            } catch (_: IOException) {
                // Skip unreadable roots safely.
            }
        }
        return found.distinctBy { it.toString() }.sortedBy { it.toString().lowercase() }
    }

    fun scanLocalApks(packageManager: PackageManager, roots: List<Path>): List<ApkFileItem> {
        return discoverApkPaths(roots).mapNotNull { path ->
            val attrs = try {
                Files.readAttributes(path, BasicFileAttributes::class.java, java.nio.file.LinkOption.NOFOLLOW_LINKS)
            } catch (_: IOException) {
                return@mapNotNull null
            }
            val fileName = path.fileName?.toString() ?: path.toString()
            val archiveInfo = getPackageArchiveInfoCompat(packageManager, path.toString())
            if (archiveInfo == null) {
                return@mapNotNull ApkFileItem(
                    path = path.toString(),
                    fileName = fileName,
                    packageName = null,
                    appLabel = fileName,
                    versionName = null,
                    versionCode = null,
                    installedVersionCode = null,
                    sizeBytes = attrs.size(),
                    lastModifiedMillis = attrs.lastModifiedTime().toMillis(),
                    status = ApkInstallStatus.CORRUPT,
                )
            }
            val pkg = archiveInfo.packageName
            val apkVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
            val appInfo = archiveInfo.applicationInfo
            appInfo?.sourceDir = path.toString()
            appInfo?.publicSourceDir = path.toString()
            val label = try {
                appInfo?.loadLabel(packageManager)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            } catch (_: Exception) {
                pkg
            }
            val installedInfo = getInstalledPackageInfoCompat(packageManager, pkg)
            val installedVersionCode = installedInfo?.let { PackageInfoCompat.getLongVersionCode(it) }
            val status = classifyApkStatus(apkVersionCode, installedVersionCode)
            ApkFileItem(
                path = path.toString(),
                fileName = fileName,
                packageName = pkg,
                appLabel = label,
                versionName = archiveInfo.versionName,
                versionCode = apkVersionCode,
                installedVersionCode = installedVersionCode,
                sizeBytes = attrs.size(),
                lastModifiedMillis = attrs.lastModifiedTime().toMillis(),
                status = status,
            )
        }.sortedWith(
            compareBy<ApkFileItem> { it.status.ordinal }
                .thenByDescending { it.sizeBytes },
        )
    }

    private fun getPackageArchiveInfoCompat(pm: PackageManager, path: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(path, 0)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getInstalledPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        fun classifyApkStatus(apkVersionCode: Long?, installedVersionCode: Long?): ApkInstallStatus {
            if (apkVersionCode == null) return ApkInstallStatus.CORRUPT
            if (installedVersionCode == null) return ApkInstallStatus.NOT_INSTALLED
            return when {
                apkVersionCode == installedVersionCode -> ApkInstallStatus.ALREADY_INSTALLED
                apkVersionCode < installedVersionCode -> ApkInstallStatus.OLDER_STALE
                else -> ApkInstallStatus.NEWER_UPDATE
            }
        }
    }
}
